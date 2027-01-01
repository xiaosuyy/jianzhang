package com.ro.wupinzhanghao;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** 数据模型 + 本地 JSON 原子存储 + Keystore 密码加密。纯本地，无网络。 */
public final class Store {

    public static final class Item {
        public String id = UUID.randomUUID().toString();
        public String name = "";
        public double value;
        public int year, month, day;      // 购买日期
        public String category = "";
        public String note = "";
        public String photo = "";          // 私有目录 photos/ 下的文件名，空=无照片
        public long createdAt = System.currentTimeMillis();
        public boolean retired;            // 已退役（卖掉/坏了/送人）：日均冻结在退役日
        public int retireYear, retireMonth, retireDay; // 退役日期，retired 时有效
        public String retireReason = "";   // 卖掉/坏了/送人/其他
        public double resaleValue;         // 转手价（退役时可选填，0=未填）
        public int warrantyYear, warrantyMonth, warrantyDay; // 保修到期日，0=未设置

        public long purchaseEpochDay() { return Logic.epochDay(year, month, day); }
        public long retireEpochDay() { return Logic.epochDay(retireYear, retireMonth, retireDay); }
        /** 持有天数：在用算到今天，退役冻结在退役日（含两端）。 */
        public long heldDays(long todayEpochDay) {
            return Logic.heldDaysUntil(purchaseEpochDay(),
                    retired ? retireEpochDay() : todayEpochDay);
        }
        public double daily(long todayEpochDay) {
            // 退役且填了转手价：按净成本摊（价值−转手价）；否则毛摊销
            if (retired && resaleValue > 0) {
                return Logic.netDailyValue(value, resaleValue, heldDays(todayEpochDay));
            }
            return Logic.dailyValue(value, heldDays(todayEpochDay));
        }
        public boolean hasWarranty() {
            return Logic.isValidDate(warrantyYear, warrantyMonth, warrantyDay);
        }
        public long warrantyEpochDay() {
            return Logic.epochDay(warrantyYear, warrantyMonth, warrantyDay);
        }
    }

    public static final class Account {
        public String id = UUID.randomUUID().toString();
        public String appName = "";
        // QQ/手机/微信/邮箱，每种方式可绑多条（v1.9）；旧单值数据自动变一条
        @SuppressWarnings("unchecked")
        public List<String>[] identifierLists = new List[]{
                new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()};

        public boolean hasMethod(int k) {
            return Logic.nonEmptyCount(identifierLists[k]) > 0;
        }

        public String firstIdentifier(int k) {
            List<String> clean = Logic.cleanIdentifiers(k, identifierLists[k]);
            return clean.isEmpty() ? "" : clean.get(0);
        }

        /** 深拷贝四种方式的标识列表（保存回滚/备份快照用）。 */
        @SuppressWarnings("unchecked")
        public List<String>[] copyIdentifierLists() {
            List<String>[] copy = new List[4];
            for (int k = 0; k < 4; k++) {
                copy[k] = identifierLists[k] == null
                        ? new ArrayList<>() : new ArrayList<>(identifierLists[k]);
            }
            return copy;
        }
        public String passwordEnc = "";    // Keystore AES-GCM 密文（Base64），绝不存明文
        public String website = "";
        public String note = "";
        public String icon = "";           // 图标库 slug，空=按名称自动匹配/首字母瓷砖
        public boolean pinned;             // 置顶（列表优先显示）
        public long createdAt = System.currentTimeMillis();
    }

    /** 每日任务定义（长期存在，每天出现在今日列表）。 */
    public static final class Task {
        public String id = UUID.randomUUID().toString();
        public String title = "";
        public String note = "";
        public long createdAt = System.currentTimeMillis();
    }

    /** 一次打卡记录。taskTitle 为打卡时快照，任务删除后历史仍显示原标题。 */
    public static final class Checkin {
        public String id = UUID.randomUUID().toString();
        public String taskId = "";
        public String taskTitle = "";
        public long epochDay;      // 打卡所属日（跨天重置判定）
        public long timeMillis;    // 打卡时刻
        public String text = "";
        public final List<String> photos = new ArrayList<>(); // photos/ 文件名，最多3
    }

    public final List<Item> items = new ArrayList<>();
    public final List<Account> accounts = new ArrayList<>();
    public final List<Task> tasks = new ArrayList<>();
    public final List<Checkin> checkins = new ArrayList<>();
    /** 加载时主文件损坏、已从备份恢复（或两者都坏）时为真，UI 要明确提示用户。 */
    public boolean recoveredFromBackup;
    public boolean dataLost;
    /** 读到的是旧版明文数据，UI 应立即 save() 迁移为加密信封。 */
    public boolean legacyPlaintext;
    /** 主文件成功以加密信封读入（save 时旧主文件可直接转 .bak 作上一版备份，
     *  不必再覆盖写一份相同内容；旧明文则必须覆盖 .bak 不留明文副本）。 */
    private boolean mainEncrypted;
    /** 主文件内容已知完好（成功读入或刚保存成功）。从 .bak 恢复/两份都坏时为假，
     *  save 时绝不把坏主文件轮转成 .bak 覆盖唯一好备份。 */
    private boolean mainKnownGood;

    /** 今天的年月日（本地时区），导入/加载钳制未来日期用。 */
    private static int[] todayYmd() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        return new int[]{c.get(java.util.Calendar.YEAR),
                c.get(java.util.Calendar.MONTH) + 1,
                c.get(java.util.Calendar.DAY_OF_MONTH)};
    }

    /** 未来购买/退役日期钳到今天（毒数据/改过系统日期的备份），金额收两位小数。 */
    private static void sanitizeItemDates(Item it) {
        int[] t = todayYmd();
        long today = Logic.epochDay(t[0], t[1], t[2]);
        if (Logic.isValidDate(it.year, it.month, it.day)
                && it.purchaseEpochDay() > today) {
            it.year = t[0]; it.month = t[1]; it.day = t[2];
        }
        if (it.retired && Logic.isValidDate(it.retireYear, it.retireMonth, it.retireDay)
                && it.retireEpochDay() > today) {
            it.retireYear = t[0]; it.retireMonth = t[1]; it.retireDay = t[2];
        }
        it.value = Math.round(it.value * 100.0) / 100.0;
        if (Double.isNaN(it.resaleValue) || Double.isInfinite(it.resaleValue)
                || it.resaleValue < 0 || it.resaleValue > Logic.MAX_VALUE) {
            it.resaleValue = 0;
        }
        it.resaleValue = Math.round(it.resaleValue * 100.0) / 100.0;
        if (!Logic.isValidDate(it.warrantyYear, it.warrantyMonth, it.warrantyDay)) {
            it.warrantyYear = 0; it.warrantyMonth = 0; it.warrantyDay = 0;
        }
    }

    private final File dir;
    private final File mainFile;
    private final File bakFile;
    private final File tmpFile;

    public Store(Context ctx) {
        dir = ctx.getFilesDir();
        mainFile = new File(dir, "data.json");
        bakFile = new File(dir, "data.json.bak");
        tmpFile = new File(dir, "data.json.tmp");
    }

    public File photoDir() {
        File d = new File(dir, "photos");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public File photoFile(String name) {
        // 只取文件名，防毒数据用 ../ 穿越到 data.json 等文件
        String safe = name == null ? "" : new File(name).getName();
        return new File(photoDir(), safe);
    }

    /**
     * 解析账号标识：优先新格式 identifierLists（数组的数组），
     * 没有则回退旧格式 identifiers（每种方式一个字符串，自动变一条）。
     * 两种都在时以新格式为准。结果经清洗（去空去重截上限）。
     */
    @SuppressWarnings("unchecked")
    static List<String>[] parseIdentifierLists(JSONObject o) {
        List<String>[] out = new List[4];
        for (int k = 0; k < 4; k++) out[k] = new ArrayList<>();
        // 原始条数扫描上限：毒备份塞几百万条时解析期不爆内存/时间，
        // 清洗后本来也只留 10 条；元素只认字符串，数字/对象等不转垃圾标识。
        final int scanCap = 100;
        JSONArray lists = o.optJSONArray("identifierLists");
        if (lists != null) {
            for (int k = 0; k < 4 && k < lists.length(); k++) {
                JSONArray arr = lists.optJSONArray(k);
                if (arr != null) {
                    for (int j = 0; j < arr.length() && j < scanCap; j++) {
                        Object v = arr.opt(j);
                        if (v instanceof String) out[k].add((String) v);
                    }
                } else {
                    // 容错：某一位写成了单字符串也认
                    Object v = lists.opt(k);
                    if (v instanceof String && !((String) v).isEmpty()) out[k].add((String) v);
                }
                out[k] = Logic.cleanIdentifiers(k, out[k]);
            }
        }
        JSONArray ids = o.optJSONArray("identifiers");
        if (ids != null) {
            // 逐方式回退：某方式新格式为空才看旧格式同位，
            // 新旧不一致（外部工具/半损坏）时不丢其余方式。
            for (int k = 0; k < 4 && k < ids.length(); k++) {
                if (!out[k].isEmpty()) continue;
                JSONArray arr = ids.optJSONArray(k);
                if (arr != null) {
                    for (int j = 0; j < arr.length() && j < scanCap; j++) {
                        Object v = arr.opt(j);
                        if (v instanceof String) out[k].add((String) v);
                    }
                } else {
                    Object v = ids.opt(k);
                    if (v instanceof String && !((String) v).trim().isEmpty()) {
                        out[k].add((String) v);
                    }
                }
                out[k] = Logic.cleanIdentifiers(k, out[k]);
            }
        }
        return out;
    }

    /**
     * 写账号标识：新格式 identifierLists 全量 + 旧格式 identifiers 只写每种
     * 方式第一条——降级装回旧版 App 时至少主要标识还在，不整条丢。
     */
    private static void putIdentifiers(JSONObject o, Account ac) throws Exception {
        JSONArray lists = new JSONArray();
        JSONArray legacy = new JSONArray();
        for (int k = 0; k < 4; k++) {
            List<String> clean = Logic.cleanIdentifiers(k, ac.identifierLists[k]);
            JSONArray arr = new JSONArray();
            for (String v : clean) arr.put(v);
            lists.put(arr);
            legacy.put(clean.isEmpty() ? "" : clean.get(0));
        }
        o.put("identifierLists", lists);
        o.put("identifiers", legacy);
    }

    // ---------- 记事解析/写入（加载与备份共用，毒数据逐条清洗） ----------
    static List<Task> parseTasks(JSONArray ta, java.util.Set<String> seenIds, int[] skipped) {
        List<Task> out = new ArrayList<>();
        if (ta == null) return out;
        for (int i = 0; i < ta.length(); i++) {
            if (out.size() >= 1000) { if (skipped != null) skipped[0]++; continue; }
            JSONObject o = ta.optJSONObject(i);
            if (o == null) { if (skipped != null) skipped[0]++; continue; }
            Task t = new Task();
            t.id = o.optString("id", t.id);
            t.title = o.optString("title", "").trim();
            t.note = o.optString("note", "");
            t.createdAt = o.optLong("createdAt", 0);
            if (t.title.isEmpty() || t.title.length() > 60) {
                if (skipped != null) skipped[0]++; continue;
            }
            if (t.note.length() > 500) t.note = t.note.substring(0, 500);
            if (t.id.isEmpty() || !seenIds.add(t.id)) t.id = UUID.randomUUID().toString();
            seenIds.add(t.id);
            out.add(t);
        }
        return out;
    }

    static List<Checkin> parseCheckins(JSONArray ca, java.util.Set<String> seenIds, int[] skipped) {
        List<Checkin> out = new ArrayList<>();
        if (ca == null) return out;
        int[] t = todayYmd();
        long today = Logic.epochDay(t[0], t[1], t[2]);
        for (int i = 0; i < ca.length(); i++) {
            if (out.size() >= 20000) { if (skipped != null) skipped[0]++; continue; }
            JSONObject o = ca.optJSONObject(i);
            if (o == null) { if (skipped != null) skipped[0]++; continue; }
            Checkin c = new Checkin();
            c.id = o.optString("id", c.id);
            c.taskId = o.optString("taskId", "");
            c.taskTitle = o.optString("taskTitle", "").trim();
            c.epochDay = o.optLong("epochDay", Long.MIN_VALUE);
            c.timeMillis = o.optLong("timeMillis", 0);
            c.text = Logic.cleanCheckinText(o.optString("text", ""));
            List<String> names = new ArrayList<>();
            JSONArray pa = o.optJSONArray("photos");
            if (pa != null) {
                for (int j = 0; j < pa.length() && j < 20; j++) {
                    Object v = pa.opt(j);
                    if (v instanceof String) names.add((String) v);
                }
            }
            c.photos.addAll(Logic.cleanCheckinPhotos(names));
            // 日期不合法/未来日期的打卡丢弃（毒数据），标题缺失用占位不丢记录
            if (c.epochDay == Long.MIN_VALUE || c.epochDay > today
                    || c.epochDay < Logic.epochDay(1970, 1, 1)) {
                if (skipped != null) skipped[0]++; continue;
            }
            if (c.taskTitle.isEmpty()) c.taskTitle = "每日任务";
            if (c.taskTitle.length() > 60) c.taskTitle = c.taskTitle.substring(0, 60);
            if (c.timeMillis < 0) c.timeMillis = 0;
            if (c.id.isEmpty() || !seenIds.add(c.id)) c.id = UUID.randomUUID().toString();
            seenIds.add(c.id);
            out.add(c);
        }
        return out;
    }

    static JSONArray tasksToJson(List<Task> list) throws Exception {
        JSONArray arr = new JSONArray();
        for (Task t : list) {
            JSONObject o = new JSONObject();
            o.put("id", t.id); o.put("title", t.title); o.put("note", t.note);
            o.put("createdAt", t.createdAt);
            arr.put(o);
        }
        return arr;
    }

    static JSONArray checkinsToJson(List<Checkin> list) throws Exception {
        JSONArray arr = new JSONArray();
        for (Checkin c : list) {
            JSONObject o = new JSONObject();
            o.put("id", c.id); o.put("taskId", c.taskId);
            o.put("taskTitle", c.taskTitle); o.put("epochDay", c.epochDay);
            o.put("timeMillis", c.timeMillis); o.put("text", c.text);
            JSONArray pa = new JSONArray();
            for (String name : Logic.cleanCheckinPhotos(c.photos)) pa.put(name);
            o.put("photos", pa);
            arr.put(o);
        }
        return arr;
    }

    // ---------- 加载：主文件 -> 备份 -> 空（不崩、不造假数据） ----------
    public void load() {
        items.clear();
        accounts.clear();
        tasks.clear();
        checkins.clear();
        recoveredFromBackup = false;
        dataLost = false;
        legacyPlaintext = false;
        mainEncrypted = false;
        mainKnownGood = false;
        // 上次保存中途崩溃残留的 tmp（内容是加密信封）清掉，不留垃圾
        try { if (tmpFile.exists()) tmpFile.delete(); } catch (Exception ignored) {}
        if (!mainFile.exists() && !bakFile.exists()) return; // 首次启动，空状态
        if (tryLoad(mainFile, true)) {
            mainKnownGood = true;
            return;
        }
        if (tryLoad(bakFile, false)) {
            recoveredFromBackup = true;
            return;
        }
        dataLost = true; // 两份都坏：空状态启动并提示，坏文件保留不覆盖，直到用户新增数据保存
    }

    private boolean tryLoad(File f, boolean isMain) {
        try {
            if (!f.exists() || f.length() == 0) return false;
            byte[] bytes = readAll(f);
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            if (root.optInt("enc", 0) == 1) {
                // 整库加密信封：Keystore AES-256-GCM，密钥不出 Keystore
                String plain = decryptDb(root.getString("data"));
                if (isMain) mainEncrypted = true;
                root = new JSONObject(plain);
            } else {
                // 无 enc 字段 = v1.3 及以前的明文旧数据，正常读入；
                // 标记后由 UI 立即 save() 迁移为加密信封，不等用户改数据。
                legacyPlaintext = true;
            }
            List<Item> newItems = new ArrayList<>();
            List<Account> newAccounts = new ArrayList<>();
            java.util.Set<String> seenIds = new java.util.HashSet<>();
            JSONArray ia = root.optJSONArray("items");
            if (ia != null) {
                for (int i = 0; i < ia.length() && newItems.size() < 10000; i++) {
                    JSONObject o = ia.optJSONObject(i);
                    if (o == null) continue; // 单条毒数据只跳过该条，不拖垮整库
                    Item it = new Item();
                    it.id = o.optString("id", it.id);
                    it.name = o.optString("name", "").trim();
                    it.value = o.optDouble("value", 0);
                    it.year = o.optInt("year", 1970);
                    it.month = o.optInt("month", 1);
                    it.day = o.optInt("day", 1);
                    it.category = o.optString("category", "");
                    it.note = o.optString("note", "");
                    it.photo = Logic.safePhotoName(o.optString("photo", ""));
                    it.createdAt = o.optLong("createdAt", 0);
                    it.retired = o.optBoolean("retired", false);
                    it.retireYear = o.optInt("retireYear", 0);
                    it.retireMonth = o.optInt("retireMonth", 0);
                    it.retireDay = o.optInt("retireDay", 0);
                    it.retireReason = o.optString("retireReason", "");
                    it.resaleValue = o.optDouble("resaleValue", 0);
                    it.warrantyYear = o.optInt("warrantyYear", 0);
                    it.warrantyMonth = o.optInt("warrantyMonth", 0);
                    it.warrantyDay = o.optInt("warrantyDay", 0);
                    if (it.retireReason.length() > 20) it.retireReason = it.retireReason.substring(0, 20);
                    sanitizeItemDates(it);
                    // 退役日期不合法（旧数据/毒数据）则按在用处理，不丢整条
                    if (it.retired && (!Logic.isValidDate(it.retireYear, it.retireMonth, it.retireDay)
                            || it.retireEpochDay() < it.purchaseEpochDay())) {
                        it.retired = false;
                        it.retireReason = "";
                    }
                    if (it.name.length() > 60) it.name = it.name.substring(0, 60);
                    if (it.category.length() > 30) it.category = it.category.substring(0, 30);
                    if (it.note.length() > 500) it.note = it.note.substring(0, 500);
                    if (!it.name.isEmpty() && Logic.isValidDate(it.year, it.month, it.day)
                            && it.value > 0 && it.value <= Logic.MAX_VALUE
                            && !Double.isNaN(it.value) && !Double.isInfinite(it.value)) {
                        if (it.id.isEmpty() || !seenIds.add(it.id)) it.id = UUID.randomUUID().toString();
                        seenIds.add(it.id);
                        newItems.add(it);
                    }
                }
            }
            JSONArray aa = root.optJSONArray("accounts");
            if (aa != null) {
                for (int i = 0; i < aa.length() && newAccounts.size() < 10000; i++) {
                    JSONObject o = aa.optJSONObject(i);
                    if (o == null) continue;
                    Account ac = new Account();
                    ac.id = o.optString("id", ac.id);
                    ac.appName = o.optString("appName", "").trim();
                    ac.identifierLists = parseIdentifierLists(o);
                    ac.passwordEnc = o.optString("passwordEnc", "");
                    ac.website = o.optString("website", "");
                    ac.note = o.optString("note", "");
                    ac.icon = IconMatch.sanitizeSlug(o.optString("icon", ""));
                    ac.pinned = o.optBoolean("pinned", false);
                    ac.createdAt = o.optLong("createdAt", 0);
                    if (ac.appName.length() > 60) ac.appName = ac.appName.substring(0, 60);
                    if (ac.passwordEnc.length() > 4096) ac.passwordEnc = "";
                    if (ac.website.length() > 200) ac.website = ac.website.substring(0, 200);
                    if (ac.note.length() > 500) ac.note = ac.note.substring(0, 500);
                    if (!ac.appName.isEmpty() && Logic.boundMethodCount(ac.identifierLists) > 0) {
                        if (ac.id.isEmpty() || !seenIds.add(ac.id)) ac.id = UUID.randomUUID().toString();
                        seenIds.add(ac.id);
                        newAccounts.add(ac);
                    }
                }
            }
            List<Task> newTasks = parseTasks(root.optJSONArray("tasks"), seenIds, null);
            List<Checkin> newCheckins = parseCheckins(root.optJSONArray("checkins"), seenIds, null);
            items.clear(); items.addAll(newItems);
            accounts.clear(); accounts.addAll(newAccounts);
            tasks.clear(); tasks.addAll(newTasks);
            checkins.clear(); checkins.addAll(newCheckins);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] readAll(File f) throws Exception {
        return readAll(f, 20L * 1024 * 1024);
    }

    private static byte[] readAll(File f, long maxBytes) throws Exception {
        if (f.length() > maxBytes) throw new IllegalStateException("file too large");
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
            return buf;
        } finally {
            in.close();
        }
    }

    // ---------- 保存：写 tmp -> fsync -> 旧主文件转 .bak -> rename 原子替换 ----------
    public boolean save() {
        try {
            JSONObject root = new JSONObject();
            root.put("version", 2);
            JSONArray ia = new JSONArray();
            for (Item it : items) {
                JSONObject o = new JSONObject();
                o.put("id", it.id);
                o.put("name", it.name);
                o.put("value", it.value);
                o.put("year", it.year);
                o.put("month", it.month);
                o.put("day", it.day);
                o.put("category", it.category);
                o.put("note", it.note);
                o.put("photo", it.photo);
                o.put("createdAt", it.createdAt);
                o.put("retired", it.retired);
                o.put("retireYear", it.retireYear);
                o.put("retireMonth", it.retireMonth);
                o.put("retireDay", it.retireDay);
                o.put("retireReason", it.retireReason);
                o.put("resaleValue", it.resaleValue);
                o.put("warrantyYear", it.warrantyYear);
                o.put("warrantyMonth", it.warrantyMonth);
                o.put("warrantyDay", it.warrantyDay);
                ia.put(o);
            }
            root.put("items", ia);
            JSONArray aa = new JSONArray();
            for (Account ac : accounts) {
                JSONObject o = new JSONObject();
                o.put("id", ac.id);
                o.put("appName", ac.appName);
                putIdentifiers(o, ac);
                o.put("passwordEnc", ac.passwordEnc == null ? "" : ac.passwordEnc);
                o.put("website", ac.website);
                o.put("note", ac.note);
                o.put("icon", ac.icon == null ? "" : ac.icon);
                o.put("pinned", ac.pinned);
                o.put("createdAt", ac.createdAt);
                aa.put(o);
            }
            root.put("accounts", aa);
            root.put("tasks", tasksToJson(tasks));
            root.put("checkins", checkinsToJson(checkins));

            // 整库加密落盘：账号标识/密码/备注/网址与物品数据全部在信封内，
            // 其他 App 即使拿到文件也读不了。加密失败直接返回 false，绝不降级明文。
            // 迁移安全：旧明文主文件先转 .bak 再写加密主文件；写成功后 .bak 也
            // 覆盖为同一份加密内容，不留明文副本；中途失败主/备至少一份完好。
            JSONObject envelope = new JSONObject();
            envelope.put("enc", 1);
            envelope.put("data", encryptDb(root.toString()));
            byte[] bytes = envelope.toString().getBytes(StandardCharsets.UTF_8);
            FileOutputStream out = new FileOutputStream(tmpFile);
            try {
                out.write(bytes);
                out.flush();
                out.getFD().sync();
            } finally {
                out.close();
            }
            // 只有主文件已知完好且是加密信封时才轮转成 .bak（上一版备份）；
            // 从 .bak 恢复/旧明文/主文件损坏时绝不动现有 .bak——它可能是唯一
            // 好备份，先把新内容稳稳写进主文件，再覆盖 .bak 为同一份加密内容。
            boolean rotate = mainKnownGood && mainEncrypted && mainFile.exists();
            if (rotate) {
                if (bakFile.exists()) bakFile.delete();
                if (!mainFile.renameTo(bakFile)) {
                    // rename 失败则复制一份作备份，不阻断保存
                    copyFile(mainFile, bakFile);
                }
            }
            if (!tmpFile.renameTo(mainFile)) {
                copyFile(tmpFile, mainFile);
                tmpFile.delete();
            }
            if (rotate && bakFile.exists()) {
                // 旧主文件本就是加密信封、已转成 .bak：保留它作上一版备份，
                // 主文件逻辑损坏时还能退回上一版；也省一次整份写入+fsync。
            } else {
                // 旧数据是明文（或首次保存）：.bak 同步为加密内容，不留明文副本；
                // 写失败则删 .bak 也不留明文。
                try {
                    FileOutputStream bout = new FileOutputStream(bakFile);
                    try {
                        bout.write(bytes);
                        bout.flush();
                        bout.getFD().sync();
                    } finally {
                        bout.close();
                    }
                } catch (Exception e) {
                    bakFile.delete();
                }
            }
            mainEncrypted = true;
            mainKnownGood = true;
            legacyPlaintext = false;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void copyFile(File src, File dst) throws Exception {
        FileInputStream in = new FileInputStream(src);
        FileOutputStream out = new FileOutputStream(dst);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            out.getFD().sync();
        } finally {
            in.close();
            out.close();
        }
    }


    // ---------- 备份导出/导入（纯本地 JSON，含照片 Base64） ----------
    /** 备份解析结果：物品/账号（密码为明文，导入时重新加密）+ 照片 Base64 表。 */
    public static final class BackupData {
        public final List<Item> items = new ArrayList<>();
        public final List<Account> accounts = new ArrayList<>();
        public final List<Task> tasks = new ArrayList<>();
        public final List<Checkin> checkins = new ArrayList<>();
        public final List<String> plainPasswords = new ArrayList<>(); // 与 accounts 一一对应
        public final java.util.Map<String, String> photos = new java.util.HashMap<>(); // 文件名 -> Base64
        public int skipped;
        public long exportedAt; // 备份导出时间（导入确认时显示，分清新旧备份）
    }

    /**
     * 生成备份 JSON。plainPasswords 与 accounts 一一对应（导出前由 UI 解密），
     * photoBase64 为照片文件名 -> Base64。密码在备份里是明文，
     * UI 必须警告用户或先用 Logic.encryptBackup 口令加密整份文件。
     */
    public String exportBackupJson(List<Item> exportItems, List<Account> exportAccounts,
                                   List<String> plainPasswords,
                                   java.util.Map<String, String> photoBase64) throws Exception {
        return exportBackupJson(exportItems, exportAccounts, plainPasswords, photoBase64,
                new ArrayList<>(), new ArrayList<>());
    }

    public String exportBackupJson(List<Item> exportItems, List<Account> exportAccounts,
                                   List<String> plainPasswords,
                                   java.util.Map<String, String> photoBase64,
                                   List<Task> exportTasks,
                                   List<Checkin> exportCheckins) throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "简账");
        root.put("format", "jianzhang-backup");
        root.put("version", 3); // v3=记事任务/打卡；旧备份无此字段导入兼容
        root.put("exportedAt", System.currentTimeMillis());
        JSONArray ia = new JSONArray();
        for (Item it : exportItems) {
            JSONObject o = new JSONObject();
            o.put("id", it.id); o.put("name", it.name); o.put("value", it.value);
            o.put("year", it.year); o.put("month", it.month); o.put("day", it.day);
            o.put("category", it.category); o.put("note", it.note);
            o.put("photo", it.photo); o.put("createdAt", it.createdAt);
            o.put("retired", it.retired);
            o.put("retireYear", it.retireYear); o.put("retireMonth", it.retireMonth);
            o.put("retireDay", it.retireDay); o.put("retireReason", it.retireReason);
            o.put("resaleValue", it.resaleValue);
            o.put("warrantyYear", it.warrantyYear);
            o.put("warrantyMonth", it.warrantyMonth);
            o.put("warrantyDay", it.warrantyDay);
            ia.put(o);
        }
        root.put("items", ia);
        JSONArray aa = new JSONArray();
        for (int i = 0; i < exportAccounts.size(); i++) {
            Account ac = exportAccounts.get(i);
            JSONObject o = new JSONObject();
            o.put("id", ac.id); o.put("appName", ac.appName);
            putIdentifiers(o, ac);
            o.put("password", i < plainPasswords.size() && plainPasswords.get(i) != null
                    ? plainPasswords.get(i) : "");
            o.put("website", ac.website); o.put("note", ac.note);
            o.put("icon", ac.icon == null ? "" : ac.icon);
            o.put("pinned", ac.pinned);
            o.put("createdAt", ac.createdAt);
            aa.put(o);
        }
        root.put("accounts", aa);
        root.put("tasks", tasksToJson(exportTasks));
        root.put("checkins", checkinsToJson(exportCheckins));
        JSONObject ph = new JSONObject();
        for (java.util.Map.Entry<String, String> e : photoBase64.entrySet()) {
            ph.put(e.getKey(), e.getValue());
        }
        root.put("photos", ph);
        return root.toString();
    }

    /** 解析备份 JSON 并逐条校验；格式不对抛异常，不合法条目跳过并计数。 */
    public static BackupData parseBackupJson(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        if (!"jianzhang-backup".equals(root.optString("format", ""))) {
            throw new IllegalArgumentException("不是简账备份文件");
        }
        BackupData out = new BackupData();
        out.exportedAt = root.optLong("exportedAt", 0);
        java.util.Set<String> seenIds = new java.util.HashSet<>();
        JSONArray ia = root.optJSONArray("items");
        if (ia != null) {
            for (int i = 0; i < ia.length(); i++) {
                if (out.items.size() >= 10000) { out.skipped++; continue; }
                JSONObject o = ia.optJSONObject(i);
                if (o == null) { out.skipped++; continue; }
                Item it = new Item();
                it.id = o.optString("id", it.id);
                it.name = o.optString("name", "").trim();
                it.value = o.optDouble("value", 0);
                it.year = o.optInt("year", 0); it.month = o.optInt("month", 0);
                it.day = o.optInt("day", 0);
                it.category = o.optString("category", "");
                it.note = o.optString("note", "");
                it.photo = Logic.safePhotoName(o.optString("photo", ""));
                it.createdAt = o.optLong("createdAt", 0);
                it.retired = o.optBoolean("retired", false);
                it.retireYear = o.optInt("retireYear", 0);
                it.retireMonth = o.optInt("retireMonth", 0);
                it.retireDay = o.optInt("retireDay", 0);
                it.retireReason = o.optString("retireReason", "");
                it.resaleValue = o.optDouble("resaleValue", 0);
                it.warrantyYear = o.optInt("warrantyYear", 0);
                it.warrantyMonth = o.optInt("warrantyMonth", 0);
                it.warrantyDay = o.optInt("warrantyDay", 0);
                sanitizeItemDates(it); // 未来日期钳到今天、金额收两位小数
                if (it.name.isEmpty() || it.name.length() > 60
                        || !Logic.isValidDate(it.year, it.month, it.day)
                        || !(it.value > 0) || it.value > Logic.MAX_VALUE
                        || Double.isNaN(it.value) || Double.isInfinite(it.value)) {
                    out.skipped++; continue;
                }
                if (it.category.length() > 30) it.category = it.category.substring(0, 30);
                if (it.note.length() > 500) it.note = it.note.substring(0, 500);
                if (it.retireReason.length() > 20) it.retireReason = it.retireReason.substring(0, 20);
                if (it.retired && (!Logic.isValidDate(it.retireYear, it.retireMonth, it.retireDay)
                        || it.retireEpochDay() < it.purchaseEpochDay())) {
                    it.retired = false; it.retireReason = "";
                }
                if (it.id.isEmpty() || !seenIds.add(it.id)) it.id = UUID.randomUUID().toString();
                seenIds.add(it.id);
                out.items.add(it);
            }
        }
        JSONArray aa = root.optJSONArray("accounts");
        if (aa != null) {
            for (int i = 0; i < aa.length(); i++) {
                if (out.accounts.size() >= 10000) { out.skipped++; continue; }
                JSONObject o = aa.optJSONObject(i);
                if (o == null) { out.skipped++; continue; }
                Account ac = new Account();
                ac.id = o.optString("id", ac.id);
                ac.appName = o.optString("appName", "").trim();
                ac.identifierLists = parseIdentifierLists(o);
                String pw = o.optString("password", "");
                ac.website = o.optString("website", "");
                ac.note = o.optString("note", "");
                ac.icon = IconMatch.sanitizeSlug(o.optString("icon", ""));
                ac.pinned = o.optBoolean("pinned", false);
                ac.createdAt = o.optLong("createdAt", 0);
                if (ac.appName.isEmpty() || ac.appName.length() > 60
                        || Logic.boundMethodCount(ac.identifierLists) == 0 || pw.length() > 256) {
                    out.skipped++; continue;
                }
                if (ac.website.length() > 200) ac.website = ac.website.substring(0, 200);
                if (ac.note.length() > 500) ac.note = ac.note.substring(0, 500);
                if (ac.id.isEmpty() || !seenIds.add(ac.id)) ac.id = UUID.randomUUID().toString();
                seenIds.add(ac.id);
                out.accounts.add(ac);
                out.plainPasswords.add(pw);
            }
        }
        // 记事（旧备份无此字段 -> 空列表，不报错）
        int[] skippedBox = {out.skipped};
        out.tasks.addAll(parseTasks(root.optJSONArray("tasks"), seenIds, skippedBox));
        out.checkins.addAll(parseCheckins(root.optJSONArray("checkins"), seenIds, skippedBox));
        out.skipped = skippedBox[0];
        JSONObject ph = root.optJSONObject("photos");
        if (ph != null) {
            java.util.Iterator<String> keys = ph.keys();
            long totalB64 = 0;
            while (keys.hasNext()) {
                String key = keys.next();
                String safe = Logic.safePhotoName(key);
                String b64 = ph.optString(key, "");
                // 单张上限约 56MB、总量上限约 160MB、张数上限 1000：
                // 超限丢弃该照片不丢整份备份，也防毒备份把内存撑爆
                if (!safe.isEmpty() && !b64.isEmpty() && b64.length() <= 56 * 1024 * 1024
                        && out.photos.size() < 3000
                        && totalB64 + b64.length() <= 240L * 1024 * 1024) {
                    out.photos.put(safe, b64);
                    totalB64 += b64.length();
                }
            }
        }
        return out;
    }

    // ---------- Keystore 密钥（整库/密码/照片三把，缓存避免每次重载 KeyStore） ----------
    private static final String DB_KEY_ALIAS = "wupinzhanghao_db_key";
    private static final String KEY_ALIAS = "wupinzhanghao_pw_key";
    private static final String PHOTO_KEY_ALIAS = "wupinzhanghao_photo_key";
    /** 照片备用密钥：旧密钥不可用且已有加密照片时启用，与旧密钥双密钥并行解密。 */
    private static final String PHOTO_KEY_ALIAS_V2 = "wupinzhanghao_photo_key_v2";
    /** 最近一次照片加密失败的诊断（仅异常类名，无敏感数据），供 UI 展示定位。 */
    private static volatile String lastPhotoCryptoDiagnostic = "";

    public static String lastPhotoCryptoDiagnostic() {
        return lastPhotoCryptoDiagnostic;
    }
    private static final java.util.Map<String, SecretKey> KEY_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static synchronized SecretKey getOrCreateKey(String alias) throws Exception {
        SecretKey cached = KEY_CACHE.get(alias);
        if (cached != null) return cached;
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        SecretKey key;
        if (ks.containsAlias(alias)) {
            key = ((KeyStore.SecretKeyEntry) ks.getEntry(alias, null)).getSecretKey();
        } else {
            KeyGenerator gen = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(alias,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256);
            // 不再 setUnlockedDeviceRequired(true)：v1.5 起新建密钥带此参数，
            // 在部分机型/锁屏状态竞态下加密会抛 UserNotAuthenticatedException，
            // 兼容性优先去掉（App 在前台使用时设备本已解锁，防护收益有限）。
            // 已存在的旧密钥规格不变、数据照常可解，不做强制轮换以免丢数据；
            // 照片密钥另有自愈路径（见 encryptPhotoWithHealing）。
            // 随机 IV 要求保持默认开启并显式声明：加密时 IV 由 Keystore 生成，
            // 调用方自备 IV 会被拒绝（v1.5-v1.7 照片加密失败根源，见 Logic）。
            spec.setRandomizedEncryptionRequired(true);
            gen.init(spec.build());
            key = gen.generateKey();
        }
        KEY_CACHE.put(alias, key);
        return key;
    }

    private static SecretKey getOrCreateDbKey() throws Exception {
        return getOrCreateKey(DB_KEY_ALIAS);
    }

    /** 明文 JSON -> Base64(iv || ciphertext)。 */
    private static String encryptDb(String plain) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateDbKey());
        byte[] iv = cipher.getIV();
        byte[] ct = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] all = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, all, 0, iv.length);
        System.arraycopy(ct, 0, all, iv.length, ct.length);
        return Base64.encodeToString(all, Base64.NO_WRAP);
    }

    private static String decryptDb(String b64) throws Exception {
        byte[] all = Base64.decode(b64, Base64.NO_WRAP);
        if (all.length <= 12) throw new IllegalStateException("db ciphertext too short");
        byte[] iv = new byte[12];
        System.arraycopy(all, 0, iv, 0, 12);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateDbKey(), new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
    }

    // ---------- Keystore AES-GCM 密码加密 ----------
    /** 明文 -> Base64(iv || ciphertext)。空密码返回空串。失败抛异常由 UI 提示，绝不降级明文存。 */
    public static String encryptPassword(String plain) throws Exception {
        if (plain == null || plain.isEmpty()) return "";
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(KEY_ALIAS));
        byte[] iv = cipher.getIV();
        byte[] ct = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] all = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, all, 0, iv.length);
        System.arraycopy(ct, 0, all, iv.length, ct.length);
        return Base64.encodeToString(all, Base64.NO_WRAP);
    }

    /** 密文 -> 明文。空密文返回空串；解密失败抛异常，UI 必须明确提示而非崩溃/静默。 */
    public static String decryptPassword(String enc) throws Exception {
        if (enc == null || enc.isEmpty()) return "";
        byte[] all = Base64.decode(enc, Base64.NO_WRAP);
        if (all.length <= 12) throw new IllegalStateException("ciphertext too short");
        byte[] iv = new byte[12];
        System.arraycopy(all, 0, iv, 0, 12);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(KEY_ALIAS), new GCMParameterSpec(128, iv));
        byte[] pt = cipher.doFinal(all, 12, all.length - 12);
        return new String(pt, StandardCharsets.UTF_8);
    }

    // ---------- 照片密钥自愈 ----------
    /** 密钥是否已存在（不创建）。 */
    private static synchronized boolean keyExists(String alias) {
        try {
            if (KEY_CACHE.containsKey(alias)) return true;
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            return ks.containsAlias(alias);
        } catch (Exception e) {
            return false;
        }
    }

    /** 删除密钥别名并清缓存（仅在确认无数据依赖它时调用）。 */
    private static synchronized void deleteKey(String alias) {
        KEY_CACHE.remove(alias);
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(alias)) ks.deleteEntry(alias);
        } catch (Exception ignored) {
        }
    }

    /** photos/ 下是否存在已加密（JZPH1 头）的照片文件——决定旧密钥能否删除重建。 */
    private boolean hasEncryptedPhotoFiles() {
        File[] files = photoDir().listFiles();
        if (files == null) return false;
        // isEncryptedPhoto 要求长度 > 魔数5+IV12=17，只读 17 字节恒判假——
        // 那样自愈永远走删旧密钥分支，已有加密照片会永久解不开（复查 P1）。
        // 读满 18 字节再判。
        byte[] head = new byte[18];
        for (File f : files) {
            if (!f.isFile() || f.length() <= 17) continue;
            try (FileInputStream in = new FileInputStream(f)) {
                int off = 0;
                while (off < head.length) {
                    int n = in.read(head, off, head.length - off);
                    if (n < 0) break;
                    off += n;
                }
                if (off == head.length && Logic.isEncryptedPhoto(head)) return true;
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    /**
     * 照片加密（带坏密钥自愈）：
     * 1) 先用主密钥正常加密（v1.8 起 IV 由 Keystore 生成，旧密钥本身可用）。
     * 2) 失败且没有任何加密照片文件 -> 旧密钥从未成功加密过（v1.5-v1.7 的
     *    自备 IV bug 使其必然失败），安全删除重建（新密钥无解锁限制）重试一次。
     * 3) 失败且已有加密照片 -> 绝不删旧密钥（旧照片靠它解密），改用备用
     *    别名新密钥加密新照片，解密时双密钥依次尝试。
     * 全程不降级明文；最终失败抛异常并记录诊断类名。
     */
    private byte[] encryptPhotoWithHealing(byte[] plain) throws Exception {
        try {
            byte[] enc = Logic.encryptPhotoBytes(plain, getOrCreateKey(PHOTO_KEY_ALIAS));
            lastPhotoCryptoDiagnostic = "";
            return enc;
        } catch (Exception first) {
            lastPhotoCryptoDiagnostic = Logic.cryptoDiagnostic(first);
            try {
                byte[] enc;
                if (Logic.canRecreatePhotoKey(hasEncryptedPhotoFiles())) {
                    deleteKey(PHOTO_KEY_ALIAS);
                    enc = Logic.encryptPhotoBytes(plain, getOrCreateKey(PHOTO_KEY_ALIAS));
                } else {
                    enc = Logic.encryptPhotoBytes(plain, getOrCreateKey(PHOTO_KEY_ALIAS_V2));
                }
                lastPhotoCryptoDiagnostic = "";
                return enc;
            } catch (Exception second) {
                lastPhotoCryptoDiagnostic = Logic.cryptoDiagnostic(second);
                throw second;
            }
        }
    }

    /** 照片解密：主密钥优先，失败且备用密钥存在时再试备用（双密钥并行期）。 */
    private byte[] decryptPhotoWithFallback(byte[] raw) throws Exception {
        try {
            return Logic.decryptPhotoBytes(raw, getOrCreateKey(PHOTO_KEY_ALIAS));
        } catch (Exception first) {
            if (keyExists(PHOTO_KEY_ALIAS_V2)) {
                return Logic.decryptPhotoBytes(raw, getOrCreateKey(PHOTO_KEY_ALIAS_V2));
            }
            throw first;
        }
    }

    // ---------- 照片文件加密落盘（Keystore AES-256-GCM，格式见 Logic） ----------
    /** 读照片明文字节：加密格式自动解密；旧明文照片原样返回（等待迁移）。 */
    public byte[] readPhotoPlainBytes(String name, long maxBytes) throws Exception {
        File f = photoFile(name);
        if (!f.exists()) return null;
        if (f.length() > maxBytes + 64) throw new IllegalStateException("photo too large");
        byte[] raw = readAll(f, maxBytes + 64);
        if (Logic.isEncryptedPhoto(raw)) {
            return decryptPhotoWithFallback(raw);
        }
        return raw;
    }

    /** 把明文字节加密写入照片文件（原子：tmp -> fsync -> rename）。 */
    public void writePhotoEncrypted(File dest, byte[] plain) throws Exception {
        byte[] enc = encryptPhotoWithHealing(plain);
        File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            out.write(enc);
            out.flush();
            out.getFD().sync();
        } finally {
            out.close();
        }
        if (!tmp.renameTo(dest)) {
            copyFile(tmp, dest);
            tmp.delete();
        }
    }

    /**
     * 把旧明文照片原地迁移为加密格式（后台线程调用）。
     * 逐张：读明文 -> 加密写 tmp -> 解密校验与原文一致 -> rename 覆盖；
     * 任一步失败保留原明文文件，下次启动再试，绝不丢照片。
     * 返回成功迁移张数。
     */
    public int migratePlainPhotos(java.util.Collection<String> names) {
        int done = 0;
        for (String name : names) {
            try {
                if (name == null || name.isEmpty()) continue;
                File f = photoFile(name);
                if (!f.exists() || f.length() > 64L * 1024 * 1024) continue;
                byte[] raw = readAll(f, 64L * 1024 * 1024);
                if (Logic.isEncryptedPhoto(raw)) continue;
                byte[] enc = encryptPhotoWithHealing(raw);
                byte[] back = decryptPhotoWithFallback(enc);
                if (!java.util.Arrays.equals(back, raw)) continue;
                File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
                FileOutputStream out = new FileOutputStream(tmp);
                try {
                    out.write(enc);
                    out.flush();
                    out.getFD().sync();
                } finally {
                    out.close();
                }
                if (tmp.renameTo(f)) done++;
                else tmp.delete();
            } catch (Exception ignored) {
                // 单张失败不影响其他照片，保留原文件
            }
        }
        return done;
    }
}
