package com.ro.wupinzhanghao;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 纯逻辑层：无 Android 依赖，可在 JVM 上直接跑测试。 */
public final class Logic {
    private Logic() {}

    public static final String[] METHOD_NAMES = {"QQ", "手机号", "微信", "邮箱"};
    public static final String[] METHOD_HINTS = {"QQ 号", "手机号码", "微信号", "邮箱地址"};
    public static final double MAX_VALUE = 999999999.0;

    /** Howard Hinnant days_from_civil：公历日期 -> epoch day（1970-01-01=0）。 */
    public static long epochDay(int y, int m, int d) {
        int yy = (m <= 2) ? y - 1 : y;
        int era = Math.floorDiv(yy, 400);
        int yoe = yy - era * 400;
        int mp = (m + 9) % 12;
        int doy = (153 * mp + 2) / 5 + d - 1;
        int doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097L + doe - 719468L;
    }

    public static boolean isLeap(int y) {
        return (y % 4 == 0 && y % 100 != 0) || y % 400 == 0;
    }

    public static int daysInMonth(int y, int m) {
        switch (m) {
            case 2: return isLeap(y) ? 29 : 28;
            case 4: case 6: case 9: case 11: return 30;
            default: return 31;
        }
    }

    public static boolean isValidDate(int y, int m, int d) {
        return y >= 1970 && y <= 2100 && m >= 1 && m <= 12 && d >= 1 && d <= daysInMonth(y, m);
    }

    /** 持有天数：购买当天记 1 天；系统日期被调到购买日之前时钳到 1，不出现 0/负数。 */
    public static long heldDays(long purchaseEpochDay, long todayEpochDay) {
        long diff = todayEpochDay - purchaseEpochDay + 1;
        return diff < 1 ? 1 : diff;
    }

    /** 持有天数（退役冻结版）：购买当天记 1 天，到退役日为止（含退役当天）；
     *  退役日早于购买日时钳到 1。endEpochDay 传今天即与 heldDays 一致。 */
    public static long heldDaysUntil(long purchaseEpochDay, long endEpochDay) {
        long diff = endEpochDay - purchaseEpochDay + 1;
        return diff < 1 ? 1 : diff;
    }

    /** 退役日期校验：不能早于购买日、不能是未来。返回错误文案或 null。 */
    public static String validateRetire(long purchaseEpochDay, long retireEpochDay, long todayEpochDay) {
        if (retireEpochDay < purchaseEpochDay) return "退役日期不能早于购买日期";
        if (retireEpochDay > todayEpochDay) return "退役日期不能是未来";
        return null;
    }

    public static final String[] RETIRE_REASONS = {"卖掉", "坏了", "送人", "其他"};

    public static double dailyValue(double totalValue, long heldDays) {
        if (heldDays < 1) heldDays = 1;
        return totalValue / heldDays;
    }

    /** 总价：¥ + 千分位 + 两位小数。 */
    public static String formatMoney(double v) {
        return "¥" + String.format(Locale.US, "%,.2f", v);
    }

    /** 日均：极小值自适应小数位，绝不显示成 ¥0.00 误导。 */
    public static String formatDaily(double v) {
        if (v <= 0) return "¥0.00";
        if (v >= 0.01) return "¥" + String.format(Locale.US, "%,.2f", v);
        int decimals = 4;
        while (decimals < 8) {
            String s = String.format(Locale.US, "%." + decimals + "f", v);
            if (Double.parseDouble(s) > 0) return "¥" + trimZeros(s);
            decimals += 2;
        }
        return "<¥0.00000001";
    }

    private static String trimZeros(String s) {
        if (!s.contains(".")) return s;
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '0') end--;
        if (end > 0 && s.charAt(end - 1) == '.') end--;
        return s.substring(0, end);
    }

    /** 解析金额输入；非法返回 NaN。允许千分位逗号与 ¥ 前缀。 */
    public static double parseMoney(String raw) {
        if (raw == null) return Double.NaN;
        String s = raw.trim().replace("¥", "").replace("￥", "").trim();
        // 逗号歧义：1,299.50 是千分位；129,50 是部分键盘的小数逗号。
        // 单个逗号后跟 1-2 位数字且无小数点时按小数逗号处理，其余逗号作千分位去掉，
        // 避免把 129,50 误读成 12950。
        if (!s.contains(".") && s.matches("[0-9]+,[0-9]{1,2}")) {
            s = s.replace(",", ".");
        } else {
            s = s.replace(",", "");
        }
        if (s.isEmpty()) return Double.NaN;
        // 只接受普通十进制写法，拒绝 1e5 / +5 / NaN 等粘贴进来的怪格式
        if (!s.matches("[0-9]+(\\.[0-9]*)?|\\.[0-9]+")) return Double.NaN;
        try {
            double v = Double.parseDouble(s);
            if (Double.isNaN(v) || Double.isInfinite(v)) return Double.NaN;
            return v;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** 物品校验：返回错误文案，null 表示通过。 */
    public static String validateItem(String name, double value, long purchaseEpochDay, long todayEpochDay) {
        if (name == null || name.trim().isEmpty()) return "请填写物品名称";
        if (name.trim().length() > 60) return "名称太长了（最多 60 字）";
        if (Double.isNaN(value)) return "请填写购买价值";
        if (value <= 0) return "购买价值要大于 0";
        if (value > MAX_VALUE) return "购买价值太大了";
        if (Math.abs(value * 100 - Math.round(value * 100)) > 0.001) return "购买价值最多两位小数";
        if (purchaseEpochDay > todayEpochDay) return "购买日期不能是未来";
        return null;
    }

    /** 账号校验：selected[i] 为真时 identifiers[i] 必须非空；至少选一种。返回错误文案或 null。 */
    public static String validateAccount(String appName, boolean[] selected, String[] identifiers) {
        if (appName == null || appName.trim().isEmpty()) return "请填写 App 名称";
        if (appName.trim().length() > 60) return "App 名称太长了（最多 60 字）";
        int count = 0;
        for (int i = 0; i < 4; i++) {
            if (selected[i]) {
                count++;
                if (identifiers[i] == null || identifiers[i].trim().isEmpty()) {
                    return "请填写" + METHOD_HINTS[i] + "，或取消勾选「" + METHOD_NAMES[i] + "」";
                }
                if (identifiers[i].trim().length() > 80) return METHOD_HINTS[i] + "太长了";
            }
        }
        if (count == 0) return "至少选择一种注册方式";
        return null;
    }

    /** 轻量格式提醒（不拦截保存）：返回提醒文案或 null。 */
    public static String identifierWarning(int method, String id) {
        if (id == null) return null;
        String s = id.trim();
        if (s.isEmpty()) return null;
        switch (method) {
            case 0: // QQ：纯数字 5-12 位
                if (!s.matches("[0-9]{5,12}")) return "QQ 号一般是 5-12 位数字，确认一下？";
                break;
            case 1: // 手机号：11 位 1 开头（允许 +86 / 空格 / 横线）
                String digits = s.replaceAll("[\\s\\-]", "");
                if (digits.startsWith("+86")) digits = digits.substring(3);
                if (!digits.matches("1[0-9]{10}")) return "手机号一般是 11 位，确认一下？";
                break;
            case 3: // 邮箱
                if (!s.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) return "邮箱格式看起来不太对，确认一下？";
                break;
            default:
                break;
        }
        return null;
    }

    /** 已绑定方式数量（标识非空计数）。 */
    public static int boundCount(String[] identifiers) {
        int n = 0;
        for (String s : identifiers) if (s != null && !s.trim().isEmpty()) n++;
        return n;
    }

    // ---------- 多条标识（v1.9：同一 App 同一方式可绑多个号） ----------
    /** 每种注册方式最多几条标识。 */
    public static final int MAX_IDENTIFIERS_PER_METHOD = 10;

    /** 清洗一条方式的标识列表：trim、去空、去重（保序）、单条截 80 字、最多 10 条。 */
    public static List<String> cleanIdentifiers(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String s : raw) {
            if (s == null) continue;
            String t = s.trim();
            if (t.isEmpty()) continue;
            if (t.length() > 80) {
                int cut = 80;
                if (Character.isHighSurrogate(t.charAt(cut - 1))) cut--;
                t = t.substring(0, cut);
            }
            if (!out.contains(t)) out.add(t);
            if (out.size() >= MAX_IDENTIFIERS_PER_METHOD) break;
        }
        return out;
    }

    /** 按方式清洗：去重键走规范化（+86/空格/大小写写法算同一个），保留首条原文。 */
    public static List<String> cleanIdentifiers(int method, List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String s : raw) {
            if (s == null) continue;
            String t = s.trim();
            if (t.isEmpty()) continue;
            if (t.length() > 80) {
                int cut = 80;
                if (Character.isHighSurrogate(t.charAt(cut - 1))) cut--;
                t = t.substring(0, cut);
            }
            String key = normalizeIdentifier(method, t);
            if (key.isEmpty()) key = t;
            if (seen.add(key)) out.add(t);
            if (out.size() >= MAX_IDENTIFIERS_PER_METHOD) break;
        }
        return out;
    }

    /** 按方式判重复：规范化后相同即重复（与概览计数口径一致）。 */
    public static boolean hasDuplicateIdentifiers(int method, List<String> raw) {
        if (raw == null) return false;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String s : raw) {
            if (s == null) continue;
            String t = s.trim();
            if (t.isEmpty()) continue;
            String key = normalizeIdentifier(method, t);
            if (key.isEmpty()) key = t;
            if (!seen.add(key)) return true;
        }
        return false;
    }

    /** 原始列表里是否有重复（trim 后相同且非空），保存时提示自动去重。 */
    public static boolean hasDuplicateIdentifiers(List<String> raw) {
        if (raw == null) return false;
        List<String> seen = new ArrayList<>();
        for (String s : raw) {
            if (s == null) continue;
            String t = s.trim();
            if (t.isEmpty()) continue;
            if (seen.contains(t)) return true;
            seen.add(t);
        }
        return false;
    }

    /** 非空标识条数（去重前，校验超上限用）。 */
    public static int nonEmptyCount(List<String> raw) {
        int n = 0;
        if (raw != null) for (String s : raw) if (s != null && !s.trim().isEmpty()) n++;
        return n;
    }

    /** 多条版账号校验：selected[i] 为真时该方式至少一条非空、至多 10 条。 */
    public static String validateAccountMulti(String appName, boolean[] selected,
                                              List<String>[] identifierLists) {
        if (appName == null || appName.trim().isEmpty()) return "请填写 App 名称";
        if (appName.trim().length() > 60) return "App 名称太长了（最多 60 字）";
        int count = 0;
        for (int i = 0; i < 4; i++) {
            if (!selected[i]) continue;
            count++;
            List<String> list = identifierLists == null ? null : identifierLists[i];
            if (nonEmptyCount(list) == 0) {
                return "请填写" + METHOD_HINTS[i] + "，或取消勾选「" + METHOD_NAMES[i] + "」";
            }
            if (nonEmptyCount(list) > MAX_IDENTIFIERS_PER_METHOD) {
                return METHOD_NAMES[i] + "最多添加 " + MAX_IDENTIFIERS_PER_METHOD + " 个";
            }
            if (list != null) {
                for (String s : list) {
                    if (s != null && s.trim().length() > 80) return METHOD_HINTS[i] + "太长了";
                }
            }
        }
        if (count == 0) return "至少选择一种注册方式";
        return null;
    }

    /** 已绑定方式数量（多条版：该方式至少一条非空算绑定）。 */
    public static int boundMethodCount(List<String>[] identifierLists) {
        int n = 0;
        if (identifierLists == null) return 0;
        for (List<String> list : identifierLists) {
            if (nonEmptyCount(list) > 0) n++;
        }
        return n;
    }

    /** 标识总条数（清洗后口径：去空去重截上限）。 */
    public static int totalIdentifierCount(List<String>[] identifierLists) {
        int n = 0;
        if (identifierLists == null) return 0;
        for (int i = 0; i < identifierLists.length; i++) {
            n += cleanIdentifiers(i, identifierLists[i]).size();
        }
        return n;
    }

    /** 搜索命中：名称或任一条标识包含关键词（小写比较，q 已小写）。 */
    public static boolean accountMatches(String appName, List<String>[] identifierLists, String q) {
        if (q == null || q.isEmpty()) return true;
        if (appName != null && appName.toLowerCase(Locale.ROOT).contains(q)) return true;
        if (identifierLists == null) return false;
        for (int i = 0; i < identifierLists.length; i++) {
            List<String> list = identifierLists[i];
            if (list == null) continue;
            // 规范化后再比：存 "+86 138 0013 8000" 搜 "1380013" 也能命中
            String nq = normalizeIdentifier(i, q);
            for (String s : list) {
                if (s == null) continue;
                if (s.toLowerCase(Locale.ROOT).contains(q)) return true;
                if (!nq.isEmpty() && normalizeIdentifier(i, s).contains(nq)) return true;
            }
        }
        return false;
    }

    /** 搜索命中（扩围版）：名称/标识之外，备注与网址也参与匹配。 */
    public static boolean accountMatches(String appName, List<String>[] identifierLists,
                                         String note, String website, String q) {
        if (accountMatches(appName, identifierLists, q)) return true;
        if (q == null || q.isEmpty()) return true;
        if (note != null && note.toLowerCase(Locale.ROOT).contains(q)) return true;
        return website != null && website.toLowerCase(Locale.ROOT).contains(q);
    }

    /** 列表摘要：第一个标识 + 总数（多于一条时「等 N 个」），无标识返回空串。 */
    public static String identifierSummary(List<String>[] identifierLists) {
        String first = "";
        int total = 0;
        if (identifierLists != null) {
            for (int i = 0; i < identifierLists.length; i++) {
                for (String s : cleanIdentifiers(i, identifierLists[i])) {
                    if (first.isEmpty()) first = s;
                    total++;
                }
            }
        }
        if (total == 0) return "";
        return total > 1 ? first + " · 等 " + total + " 个标识" : first;
    }

    /**
     * 标识规范化（统计去重用，不改用户存的原文）：
     * QQ 去空格/横线、纯数字去前导零；手机号去空格/横线/括号并剥 +86/0086/86 前缀；
     * 微信去空格并小写（微信号不分大小写）；邮箱去空格并小写。
     * 空/空白返回空串，计数时跳过。
     */
    public static String normalizeIdentifier(int method, String id) {
        if (id == null) return "";
        // 全角转半角（粘贴来源常见：全角数字/＋/空格），不换行空格按普通空格处理
        StringBuilder sb = new StringBuilder(id.length());
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c >= '\uFF01' && c <= '\uFF5E') c = (char) (c - 0xFEE0);
            else if (c == '\u3000' || c == '\u00A0') c = ' ';
            sb.append(c);
        }
        String s = sb.toString().trim();
        if (s.isEmpty()) return "";
        switch (method) {
            case 0: { // QQ
                s = s.replaceAll("[\\s\\-]", "");
                if (s.matches("[0-9]+")) {
                    int i = 0;
                    while (i < s.length() - 1 && s.charAt(i) == '0') i++;
                    s = s.substring(i);
                }
                return s.toLowerCase(Locale.ROOT);
            }
            case 1: { // 手机号
                s = s.replaceAll("[\\s\\-()（）]", "");
                if (s.startsWith("+86")) s = s.substring(3);
                else if (s.startsWith("0086")) s = s.substring(4);
                else if (s.matches("86[0-9]{11}")) s = s.substring(2);
                return s;
            }
            case 2: // 微信
                return s.replaceAll("\\s", "").toLowerCase(Locale.ROOT);
            case 3: // 邮箱
                return s.replaceAll("\\s", "").toLowerCase(Locale.ROOT);
            default:
                return s.toLowerCase(Locale.ROOT);
        }
    }

    /**
     * 四种方式各自的「不同标识个数」：跨全部账号汇总、规范化后去重。
     * 口径是标识本身有多少个（如手机号有几个），不是绑了该方式的 App 有几个；
     * 同一个号码绑多个 App 只计 1，一个 App 绑两个号码计 2。
     */
    public static int[] distinctIdentifierCounts(List<List<String>[]> accounts) {
        int[] counts = new int[4];
        if (accounts == null) return counts;
        @SuppressWarnings("unchecked")
        java.util.Set<String>[] seen = new java.util.Set[4];
        for (int i = 0; i < 4; i++) seen[i] = new java.util.HashSet<>();
        for (List<String>[] lists : accounts) {
            if (lists == null) continue;
            for (int i = 0; i < 4 && i < lists.length; i++) {
                if (lists[i] == null) continue;
                for (String s : lists[i]) {
                    String key = normalizeIdentifier(i, s);
                    if (!key.isEmpty()) seen[i].add(key);
                }
            }
        }
        for (int i = 0; i < 4; i++) counts[i] = seen[i].size();
        return counts;
    }

    /**
     * 某方式「已添加过的」标识汇总（快捷填入用）：跨全部账号收集、规范化去重、
     * 保留首次出现的原文展示（如 +86 写法保留原样），顺序为账号顺序内首次出现序。
     */
    public static List<String> distinctIdentifiers(int method,
                                                   List<List<String>[]> accounts) {
        List<String> out = new ArrayList<>();
        if (accounts == null || method < 0 || method > 3) return out;
        // 按被绑次数降序（主力号排前面），同频保持首次出现顺序
        java.util.Map<String, String> original = new java.util.LinkedHashMap<>();
        java.util.Map<String, Integer> freq = new java.util.HashMap<>();
        for (List<String>[] lists : accounts) {
            if (lists == null || method >= lists.length || lists[method] == null) continue;
            for (String s : lists[method]) {
                if (s == null) continue;
                String t = s.trim();
                String key = normalizeIdentifier(method, t);
                if (key.isEmpty()) continue;
                if (!original.containsKey(key)) original.put(key, t);
                freq.put(key, freq.containsKey(key) ? freq.get(key) + 1 : 1);
            }
        }
        List<String> keys = new ArrayList<>(original.keySet());
        java.util.Collections.sort(keys, (a, b) -> freq.get(b) - freq.get(a));
        for (String k : keys) out.add(original.get(k));
        return out;
    }

    /** 候选标识是否已在当前表单该方式里（规范化比较，+86/大小写算同一个）。 */
    public static boolean identifierAlreadyIn(int method, String candidate,
                                              List<String> current) {
        String key = normalizeIdentifier(method, candidate);
        if (key.isEmpty() || current == null) return false;
        for (String s : current) {
            if (key.equals(normalizeIdentifier(method, s))) return true;
        }
        return false;
    }

    /**
     * 快捷填入落点：优先第一个空行下标；没有空行且未达上限返回 -1（新增一行）；
     * 已达上限且无空行返回 -2（填不下）。current 为各行当前文本。
     */
    public static int quickFillTarget(List<String> current) {
        if (current != null) {
            for (int i = 0; i < current.size(); i++) {
                String s = current.get(i);
                if (s == null || s.trim().isEmpty()) return i;
            }
            if (current.size() >= MAX_IDENTIFIERS_PER_METHOD) return -2;
        }
        return -1;
    }

    /** 首字母图标配色下标：hashCode 为 Integer.MIN_VALUE 时 Math.abs 仍为负，必须掩码。 */
    public static int tileIndex(String name, int count) {
        if (count <= 0) return 0;
        int h = name == null ? 0 : name.hashCode();
        return (h & 0x7fffffff) % count;
    }

    /** 名称首字（按 code point 取，emoji/生僻字不拆代理对）。 */
    public static String firstGlyph(String name) {
        if (name == null || name.trim().isEmpty()) return "?";
        String t = name.trim();
        return new String(Character.toChars(t.codePointAt(0))).toUpperCase(Locale.ROOT);
    }

    public static String dateLabel(int y, int m, int d) {
        return y + "年" + m + "月" + d + "日";
    }

    // ---------- 备份文件口令加密（纯 Java，JVM 可测） ----------
    // PBKDF2-HmacSHA256 派生 AES-256 密钥 + AES-GCM；盐/IV 随机。
    // 格式：Base64(salt16 || iv12 || ciphertext)。口令错/数据坏抛异常。
    /** 当前备份 KDF 迭代数（OWASP 对 PBKDF2-HmacSHA256 的建议量级）；
     *  v1.4 及以前导出的是 12 万轮，导入时按文件里记录的轮数解密兼容。 */
    public static final int BACKUP_ITERATIONS = 600000;
    public static final int BACKUP_ITERATIONS_LEGACY = 120000;

    private static javax.crypto.SecretKey backupKey(char[] pass, byte[] salt, int iterations)
            throws Exception {
        javax.crypto.spec.PBEKeySpec spec =
                new javax.crypto.spec.PBEKeySpec(pass, salt, iterations, 256);
        byte[] raw = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).getEncoded();
        return new javax.crypto.spec.SecretKeySpec(raw, "AES");
    }

    public static String encryptBackup(String plainJson, char[] pass) throws Exception {
        return encryptBackup(plainJson, pass, BACKUP_ITERATIONS);
    }

    public static String encryptBackup(String plainJson, char[] pass, int iterations)
            throws Exception {
        byte[] salt = new byte[16];
        byte[] iv = new byte[12];
        java.security.SecureRandom rnd = new java.security.SecureRandom();
        rnd.nextBytes(salt);
        rnd.nextBytes(iv);
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, backupKey(pass, salt, iterations),
                new javax.crypto.spec.GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(plainJson.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        byte[] all = new byte[salt.length + iv.length + ct.length];
        System.arraycopy(salt, 0, all, 0, salt.length);
        System.arraycopy(iv, 0, all, salt.length, iv.length);
        System.arraycopy(ct, 0, all, salt.length + iv.length, ct.length);
        return java.util.Base64.getEncoder().encodeToString(all);
    }

    public static String decryptBackup(String b64, char[] pass) throws Exception {
        return decryptBackup(b64, pass, BACKUP_ITERATIONS_LEGACY);
    }

    public static String decryptBackup(String b64, char[] pass, int iterations)
            throws Exception {
        byte[] all = java.util.Base64.getDecoder().decode(b64.trim());
        if (all.length <= 28) throw new IllegalArgumentException("backup too short");
        byte[] salt = java.util.Arrays.copyOfRange(all, 0, 16);
        byte[] iv = java.util.Arrays.copyOfRange(all, 16, 28);
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(javax.crypto.Cipher.DECRYPT_MODE, backupKey(pass, salt, iterations),
                new javax.crypto.spec.GCMParameterSpec(128, iv));
        byte[] pt = c.doFinal(all, 28, all.length - 28);
        return new String(pt, java.nio.charset.StandardCharsets.UTF_8);
    }

    // ---------- 照片文件加密格式（纯 Java，JVM 可测） ----------
    // 格式："JZPH1" 魔数 || iv12 || AES-GCM 密文。密钥由 Store 的 Keystore 提供。
    private static final byte[] PHOTO_MAGIC = {'J', 'Z', 'P', 'H', '1'};

    public static boolean isEncryptedPhoto(byte[] data) {
        if (data == null || data.length <= PHOTO_MAGIC.length + 12) return false;
        for (int i = 0; i < PHOTO_MAGIC.length; i++) {
            if (data[i] != PHOTO_MAGIC[i]) return false;
        }
        return true;
    }

    public static byte[] encryptPhotoBytes(byte[] plain, javax.crypto.SecretKey key)
            throws Exception {
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        // 关键：加密时绝不自备 IV。Android Keystore 密钥默认
        // setRandomizedEncryptionRequired(true)，调用方传入 IV 会被直接拒绝
        // （InvalidAlgorithmParameterException: Caller-provided IV not permitted），
        // 这正是 v1.5-v1.7 真机「照片加密失败」的根源——JVM 单测用普通密钥
        // 不受此限，所以测试一直全绿、真机必挂。IV 交给 Cipher/Keystore
        // 随机生成，再读回存入文件头（IV 不是秘密）。
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, key);
        byte[] iv = c.getIV();
        if (iv == null || iv.length != 12) {
            throw new IllegalStateException("unexpected GCM IV length");
        }
        byte[] ct = c.doFinal(plain);
        byte[] all = new byte[PHOTO_MAGIC.length + iv.length + ct.length];
        System.arraycopy(PHOTO_MAGIC, 0, all, 0, PHOTO_MAGIC.length);
        System.arraycopy(iv, 0, all, PHOTO_MAGIC.length, iv.length);
        System.arraycopy(ct, 0, all, PHOTO_MAGIC.length + iv.length, ct.length);
        return all;
    }

    /**
     * 照片密钥自愈决策（纯逻辑可测）：加密失败后能否删除旧密钥重建。
     * 已有加密照片文件时绝不删旧密钥（删了旧照片永久解不开），改走新别名双密钥；
     * 一张加密照片都没有时（旧密钥从未成功加密过）可安全删除重建。
     */
    public static boolean canRecreatePhotoKey(boolean hasEncryptedPhotoFiles) {
        return !hasEncryptedPhotoFiles;
    }

    /** 加密失败诊断信息：只含异常类名，不含任何数据/密钥信息，可安全展示与上报。 */
    public static String cryptoDiagnostic(Throwable t) {
        if (t == null) return "";
        String n = t.getClass().getSimpleName();
        return n == null || n.isEmpty() ? "UnknownError" : n;
    }

    /** 解密照片；不是加密格式或被篡改抛异常，调用方按旧明文/损坏处理。 */
    public static byte[] decryptPhotoBytes(byte[] data, javax.crypto.SecretKey key)
            throws Exception {
        if (!isEncryptedPhoto(data)) throw new IllegalArgumentException("not encrypted photo");
        byte[] iv = java.util.Arrays.copyOfRange(
                data, PHOTO_MAGIC.length, PHOTO_MAGIC.length + 12);
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(javax.crypto.Cipher.DECRYPT_MODE, key,
                new javax.crypto.spec.GCMParameterSpec(128, iv));
        return c.doFinal(data, PHOTO_MAGIC.length + 12,
                data.length - PHOTO_MAGIC.length - 12);
    }

    /**
     * 按文件头识别图片格式（纯逻辑可测）：返回 JPEG/PNG/GIF/WebP/HEIC/AVIF/BMP/TIFF/SVG，
     * 识别不了返回空串。用于解码失败时给具体文案、以及判断能否保留原图降级存储，
     * 不依赖文件名/扩展名（选图器给的 URI 常无扩展名）。
     */
    public static String sniffImageFormat(byte[] h) {
        if (h == null || h.length < 4) return "";
        if ((h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) return "JPEG";
        if ((h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return "PNG";
        if (h[0] == 'G' && h[1] == 'I' && h[2] == 'F' && h[3] == '8') return "GIF";
        if (h[0] == 'B' && h[1] == 'M') return "BMP";
        if ((h[0] == 'I' && h[1] == 'I' && h[2] == 42 && h[3] == 0)
                || (h[0] == 'M' && h[1] == 'M' && h[2] == 0 && h[3] == 42)) return "TIFF";
        if (h.length >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') return "WebP";
        // ISO-BMFF 家族：bytes 4..7 = "ftyp"，8..11 = 主品牌
        if (h.length >= 12 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p') {
            String brand = new String(h, 8, 4, java.nio.charset.StandardCharsets.US_ASCII);
            if (brand.equals("avif") || brand.equals("avis")) return "AVIF";
            if (brand.equals("heic") || brand.equals("heix") || brand.equals("hevc")
                    || brand.equals("hevx") || brand.equals("mif1") || brand.equals("mif2")
                    || brand.equals("msf1") || brand.equals("heim") || brand.equals("heis")
                    || brand.equals("hevm") || brand.equals("hevs")) return "HEIC";
            return "";
        }
        // SVG 是文本：跳过 BOM/空白后以 < 开头且前 512 字节含 <svg
        int i = 0;
        if (h.length >= 3 && (h[0] & 0xFF) == 0xEF && (h[1] & 0xFF) == 0xBB
                && (h[2] & 0xFF) == 0xBF) i = 3;
        while (i < h.length && (h[i] == ' ' || h[i] == '\n' || h[i] == '\r' || h[i] == '\t')) i++;
        if (i < h.length && h[i] == '<') {
            String head = new String(h, 0, Math.min(h.length, 512),
                    java.nio.charset.StandardCharsets.US_ASCII).toLowerCase(Locale.ROOT);
            if (head.contains("<svg")) return "SVG";
        }
        return "";
    }

    // ---------- v1.12 新增纯逻辑 ----------
    /** epoch day -> {年,月,日}（civil_from_days，与 epochDay 互逆）。 */
    public static int[] ymdFromEpochDay(long epochDay) {
        long z = epochDay + 719468;
        long era = Math.floorDiv(z, 146097);
        long doe = z - era * 146097;
        long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
        long y = yoe + era * 400;
        long doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        long mp = (5 * doy + 2) / 153;
        long d = doy - (153 * mp + 2) / 5 + 1;
        long m = mp < 10 ? mp + 3 : mp - 9;
        if (m <= 2) y++;
        return new int[]{(int) y, (int) m, (int) d};
    }

    /** 名称判重：trim + 大小写不敏感（同名账号/物品提醒用）。 */
    public static boolean sameName(String a, String b) {
        if (a == null || b == null) return false;
        String x = a.trim(), y = b.trim();
        return !x.isEmpty() && x.equalsIgnoreCase(y);
    }

    /** 未分类显示名。用户手填这个词也按未分类合并，不出两个同名 chip。 */
    public static final String UNCATEGORIZED = "未分类";
    /** 未分类筛选哨兵：带控制字符，绝不与用户手填的任何分类名冲突。空串=全部。 */
    public static final String UNCATEGORIZED_FILTER = "\u0001uncategorized";

    /** 没填分类（空/空白）或手填「未分类」，都算未分类。 */
    public static boolean isUncategorized(String category) {
        if (category == null) return true;
        String t = category.trim();
        return t.isEmpty() || UNCATEGORIZED.equals(t);
    }

    /** 分类筛选是否命中：空=全部；哨兵=未分类；其余按 trim 后精确匹配。 */
    public static boolean categoryFilterMatches(String filter, String category) {
        if (filter == null || filter.isEmpty()) return true;
        if (UNCATEGORIZED_FILTER.equals(filter)) return isUncategorized(category);
        return category != null && filter.equals(category.trim());
    }

    /** 筛选值转显示名（哨兵不直接示人）。 */
    public static String categoryFilterLabel(String filter) {
        if (filter == null || filter.isEmpty()) return "全部分类";
        if (UNCATEGORIZED_FILTER.equals(filter)) return UNCATEGORIZED;
        return filter;
    }

    /** 常用分类（表单一键选）：日常分类体系顶层 13 类，见 CategoryLib。 */
    public static final String[] COMMON_CATEGORIES = CategoryLib.CATEGORIES;

    /** 表单分类选项：已有自定义优先（频次序），常用分类补齐去重。 */
    public static List<String> categoryOptions(List<String> existing) {
        List<String> out = distinctCategories(existing);
        for (String c : COMMON_CATEGORIES) if (!out.contains(c)) out.add(c);
        return out;
    }

    /** 按物品名称建议分类（关键词库数百词、最长命中胜出）；无命中返回空串。
     *  只供点选，绝不静默改数据。 */
    public static String suggestCategory(String name) {
        return CategoryLib.suggest(name);
    }

    /** 已有分类汇总：去空、按出现次数降序、同频按名称序（分类 chips 用，防碎片化）。
     *  手填「未分类」不进汇总，它与空分类合并走未分类筛选。 */
    public static List<String> distinctCategories(List<String> categories) {
        java.util.Map<String, Integer> freq = new java.util.LinkedHashMap<>();
        if (categories != null) {
            for (String c : categories) {
                if (c == null) continue;
                String t = c.trim();
                if (!t.isEmpty() && !UNCATEGORIZED.equals(t)) {
                    freq.put(t, freq.containsKey(t) ? freq.get(t) + 1 : 1);
                }
            }
        }
        List<String> out = new ArrayList<>(freq.keySet());
        java.util.Collections.sort(out, (a, b) -> {
            int d = freq.get(b) - freq.get(a);
            return d != 0 ? d : a.compareTo(b);
        });
        return out;
    }

    /** 搜索命中的第一条标识原文（卡片摘要优先展示它，让命中可见）；无命中返回空串。 */
    public static String matchedIdentifier(List<String>[] identifierLists, String q) {
        if (q == null || q.isEmpty() || identifierLists == null) return "";
        for (int i = 0; i < identifierLists.length; i++) {
            List<String> list = identifierLists[i];
            if (list == null) continue;
            String nq = normalizeIdentifier(i, q);
            for (String s : list) {
                if (s == null) continue;
                if (s.toLowerCase(Locale.ROOT).contains(q)) return s;
                if (!nq.isEmpty() && normalizeIdentifier(i, s).contains(nq)) return s;
            }
        }
        return "";
    }

    /** 日均里程碑阶梯：当前日均高于哪档，下一档就是哪档；已 ≤0.5 返回 0（无下一档）。 */
    public static double nextDailyTarget(double daily) {
        double[] targets = {100, 50, 20, 10, 5, 2, 1, 0.5};
        for (double t : targets) if (daily > t) return t;
        return 0;
    }

    /** 还需再持有多少天，日均（总价÷持有天数）降到 target 或以下；已达标返回 0。 */
    public static long daysToDailyTarget(double totalValue, long heldDays, double target) {
        if (target <= 0 || totalValue <= 0) return 0;
        long need = (long) Math.ceil(totalValue / target - 1e-9);
        long left = need - Math.max(1, heldDays);
        return left < 0 ? 0 : left;
    }

    /** 退役净日均：(购买价值 − 转手价) ÷ 持有天数；转手价高于原价时为负（净赚）。 */
    public static double netDailyValue(double value, double resaleValue, long heldDays) {
        if (heldDays < 1) heldDays = 1;
        return (value - Math.max(0, resaleValue)) / heldDays;
    }

    /** 转手价校验：空=0 合法；非法/负数/过大返回错误文案。raw 已 parseMoney，NaN 表示非法。 */
    public static String validateResale(boolean empty, double resale) {
        if (empty) return null;
        if (Double.isNaN(resale)) return "转手价填得不对";
        if (resale < 0) return "转手价不能是负数";
        if (resale > MAX_VALUE) return "转手价太大了";
        if (Math.abs(resale * 100 - Math.round(resale * 100)) > 0.001) {
            return "转手价最多两位小数";
        }
        return null;
    }

    /** 保修剩余天数：正数=还剩，0=今天到期，负数=已过期天数。 */
    public static long warrantyDaysLeft(long warrantyEpochDay, long todayEpochDay) {
        return warrantyEpochDay - todayEpochDay;
    }

    private static final String PW_LOWER = "abcdefghjkmnpqrstuvwxyz";
    private static final String PW_UPPER = "ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final String PW_DIGITS = "23456789";
    private static final String PW_SYMBOLS = "!@#$%^&*()-_=+";

    /** 生成强密码：至少各含一个小写/大写/数字/符号，避开易混字符（l/I/1/O/0）。 */
    public static String generatePassword(int length, java.security.SecureRandom rnd) {
        if (length < 8) length = 8;
        String all = PW_LOWER + PW_UPPER + PW_DIGITS + PW_SYMBOLS;
        char[] out = new char[length];
        out[0] = PW_LOWER.charAt(rnd.nextInt(PW_LOWER.length()));
        out[1] = PW_UPPER.charAt(rnd.nextInt(PW_UPPER.length()));
        out[2] = PW_DIGITS.charAt(rnd.nextInt(PW_DIGITS.length()));
        out[3] = PW_SYMBOLS.charAt(rnd.nextInt(PW_SYMBOLS.length()));
        for (int i = 4; i < length; i++) out[i] = all.charAt(rnd.nextInt(all.length()));
        for (int i = length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            char t = out[i]; out[i] = out[j]; out[j] = t;
        }
        return new String(out);
    }

    /** 弱密码提醒（不拦截保存）：返回原因或 null。空密码不提醒（可选字段）。 */
    public static String passwordWeakness(String pw) {
        if (pw == null || pw.isEmpty()) return null;
        if (pw.length() < 8) return "密码不到 8 位，容易被猜到";
        boolean digit = false, letter = false, other = false;
        for (int i = 0; i < pw.length(); i++) {
            char c = pw.charAt(i);
            if (Character.isDigit(c)) digit = true;
            else if (Character.isLetter(c)) letter = true;
            else other = true;
        }
        if (digit && !letter && !other) return "密码是纯数字，容易被猜到";
        if (letter && !digit && !other) return "密码是纯字母，建议加数字或符号";
        boolean same = true;
        for (int i = 1; i < pw.length(); i++) if (pw.charAt(i) != pw.charAt(0)) same = false;
        if (same) return "密码全是同一个字符，太容易猜了";
        return null;
    }

    /** 备份内照片文件名安全化：只取文件名且只允许字母数字点下划线横线。 */
    public static String safePhotoName(String name) {
        if (name == null) return "";
        String base = name.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        if (!base.matches("[A-Za-z0-9._-]+") || base.contains("..")) return "";
        return base;
    }

    // ---------- v1.23 记事纯逻辑 ----------
    /** 任务标题校验：必填、去空白后 1..60 字。返回错误或 null。 */
    public static String validateTaskTitle(String title) {
        if (title == null || title.trim().isEmpty()) return "任务标题不能为空";
        if (title.trim().length() > 60) return "任务标题太长了（最多 60 字）";
        return null;
    }
    /** 今日完成百分比 0..100；无任务为 0；done 超界钳制。 */
    public static int checkinPercent(int done, int total) {
        if (total <= 0) return 0;
        int d = Math.max(0, Math.min(done, total));
        return (int) Math.round(d * 100.0 / total);
    }
    /** 打卡是否属于某天（跨天重置判定：只认 epochDay 相等）。 */
    public static boolean isCheckinOnDay(long checkinEpochDay, long dayEpochDay) {
        return checkinEpochDay == dayEpochDay;
    }
    /** 历史分组日期头：今天/昨天/月日（跨年带年）。 */
    public static String checkinDayLabel(long epochDay, long todayEpochDay) {
        if (epochDay == todayEpochDay) return "今天";
        if (epochDay == todayEpochDay - 1) return "昨天";
        int[] ymd = ymdFromEpochDay(epochDay);
        int[] t = ymdFromEpochDay(todayEpochDay);
        if (ymd[0] == t[0]) return ymd[1] + "月" + ymd[2] + "日";
        return ymd[0] + "年" + ymd[1] + "月" + ymd[2] + "日";
    }
    /** 历史分组键排序：日期倒序，同日时间倒序。返回负数 a 在前。 */
    public static int compareCheckinDesc(long dayA, long timeA, long dayB, long timeB) {
        if (dayA != dayB) return dayA > dayB ? -1 : 1;
        if (timeA != timeB) return timeA > timeB ? -1 : 1;
        return 0;
    }
    /** 打卡文字清洗：去首尾空白、截 1000 字、null 变空。 */
    public static String cleanCheckinText(String text) {
        if (text == null) return "";
        String t = text.trim();
        return t.length() > 1000 ? t.substring(0, 1000) : t;
    }
    // ---------- v1.24 记事日历纯逻辑 ----------
    /** 星期（周一=0 … 周日=6）。1970-01-01 为周四。 */
    public static int weekdayMonFirst(long epochDay) {
        return (int) Math.floorMod(epochDay + 3, 7);
    }
    public static String weekdayName(long epochDay) {
        return new String[]{"周一", "周二", "周三", "周四", "周五", "周六", "周日"}[weekdayMonFirst(epochDay)];
    }
    /** 月历 42 格（6 行×7 列，周一开头）：首格为含 1 日那周的周一。 */
    public static long[] calendarCells(int year, int month) {
        long first = epochDay(year, month, 1);
        long start = first - weekdayMonFirst(first);
        long[] cells = new long[42];
        for (int i = 0; i < 42; i++) cells[i] = start + i;
        return cells;
    }
    /** 月份平移（跨年自动进退），返回 {年,月}。 */
    public static int[] shiftMonth(int year, int month, int delta) {
        int idx = year * 12 + (month - 1) + delta;
        return new int[]{Math.floorDiv(idx, 12), Math.floorMod(idx, 12) + 1};
    }
    /** 日历标记：0 无记录 1 部分完成（灰点） 2 全部完成（实心点）。
     *  total 为当天应打卡任务数；无任务但有记录按全部完成。 */
    public static int calendarMark(int done, int total) {
        if (done <= 0) return 0;
        if (total <= 0 || done >= total) return 2;
        return 1;
    }
    /** 当天事件弹层标题：如「12月31日 周四」，跨年带年。 */
    public static String calendarDayTitle(long epochDay, long todayEpochDay) {
        int[] ymd = ymdFromEpochDay(epochDay);
        int[] t = ymdFromEpochDay(todayEpochDay);
        String base = ymd[1] + "月" + ymd[2] + "日 " + weekdayName(epochDay);
        return ymd[0] == t[0] ? base : ymd[0] + "年" + base;
    }
    /** 打卡照片名清洗：安全名、去空去重、最多 3 张。 */
    public static java.util.List<String> cleanCheckinPhotos(java.util.List<String> names) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (names == null) return out;
        for (String n : names) {
            String safe = safePhotoName(n);
            if (!safe.isEmpty() && !out.contains(safe) && out.size() < 3) out.add(safe);
        }
        return out;
    }
}
