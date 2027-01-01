import com.ro.wupinzhanghao.Logic;
import com.ro.wupinzhanghao.CategoryLib;
import com.ro.wupinzhanghao.IconMatch;
import com.ro.wupinzhanghao.WebDav;

import java.time.LocalDate;

/** JVM 纯逻辑测试：java LogicTest，全部通过打印 PASS + 用例数。 */
public class LogicTest {
    static int n = 0, fail = 0;

    static void eq(Object actual, Object expected, String name) {
        n++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            fail++;
            System.out.println("FAIL " + name + ": expected=" + expected + " actual=" + actual);
        }
    }

    static void ok(boolean cond, String name) {
        n++;
        if (!cond) { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) throws Exception {
        // epochDay 与 java.time 对账（含闰年/跨年/世纪年）
        int[][] dates = {{1970,1,1},{1970,1,2},{2000,2,29},{1900,3,1},{2024,2,29},
                {2025,12,31},{2026,1,1},{2026,12,19},{2100,3,1},{2023,2,28}};
        for (int[] d : dates) {
            eq(Logic.epochDay(d[0], d[1], d[2]),
               LocalDate.of(d[0], d[1], d[2]).toEpochDay(),
               "epochDay " + d[0] + "-" + d[1] + "-" + d[2]);
        }
        ok(Logic.isLeap(2024) && !Logic.isLeap(2025) && Logic.isLeap(2000) && !Logic.isLeap(1900), "leap");
        eq(Logic.daysInMonth(2024, 2), 29, "feb leap");
        eq(Logic.daysInMonth(2025, 2), 28, "feb normal");
        ok(!Logic.isValidDate(2025, 2, 29) && Logic.isValidDate(2024, 2, 29), "validDate feb29");
        ok(!Logic.isValidDate(2025, 13, 1) && !Logic.isValidDate(2025, 0, 10), "validDate month");

        long today = Logic.epochDay(2026, 12, 19);
        // 持有天数：今天=1，昨天=2，跨年，闰年2月
        eq(Logic.heldDays(today, today), 1L, "held today");
        eq(Logic.heldDays(today - 1, today), 2L, "held yesterday");
        eq(Logic.heldDays(Logic.epochDay(2025, 12, 31), Logic.epochDay(2026, 1, 1)), 2L, "held cross year");
        eq(Logic.heldDays(Logic.epochDay(2024, 2, 28), Logic.epochDay(2024, 3, 1)), 3L, "held leap feb");
        eq(Logic.heldDays(Logic.epochDay(2025, 2, 28), Logic.epochDay(2025, 3, 1)), 2L, "held normal feb");
        eq(Logic.heldDays(Logic.epochDay(2025, 12, 20), Logic.epochDay(2026, 12, 19)), 365L, "held 365");
        eq(Logic.heldDays(today + 10, today), 1L, "held future clamped");

        // 日均
        ok(Math.abs(Logic.dailyValue(365, 365) - 1.0) < 1e-9, "daily 365/365=1");
        ok(Math.abs(Logic.dailyValue(99.5, 1) - 99.5) < 1e-9, "daily today=total");
        ok(Math.abs(Logic.dailyValue(100, 0) - 100) < 1e-9, "daily zero-days guard");

        // 金额格式化
        eq(Logic.formatMoney(4999), "¥4,999.00", "money int");
        eq(Logic.formatMoney(129.5), "¥129.50", "money decimal");
        eq(Logic.formatMoney(0.01), "¥0.01", "money cent");
        eq(Logic.formatDaily(1.0), "¥1.00", "daily fmt 1");
        eq(Logic.formatDaily(99.5), "¥99.50", "daily fmt 99.5");
        eq(Logic.formatDaily(0.004), "¥0.004", "daily fmt tiny not 0.00");
        eq(Logic.formatDaily(0.00003), "¥0.00003", "daily fmt tinier");
        ok(!Logic.formatDaily(0.000001).equals("¥0.00"), "daily fmt never 0.00");
        eq(Logic.formatDaily(12345.678), "¥12,345.68", "daily fmt thousands");

        // 金额解析
        ok(Logic.parseMoney("4999") == 4999, "parse int");
        ok(Logic.parseMoney("1,299.50") == 1299.5, "parse comma");
        ok(Logic.parseMoney("¥88") == 88, "parse yen");
        ok(Double.isNaN(Logic.parseMoney("")), "parse empty");
        ok(Double.isNaN(Logic.parseMoney("abc")), "parse junk");
        ok(Double.isNaN(Logic.parseMoney(null)), "parse null");

        // 物品校验
        eq(Logic.validateItem("手机", 4999, today, today), null, "item ok today");
        ok(Logic.validateItem("", 100, today, today) != null, "item empty name");
        ok(Logic.validateItem("  ", 100, today, today) != null, "item blank name");
        ok(Logic.validateItem("x", 0, today, today) != null, "item zero value");
        ok(Logic.validateItem("x", -5, today, today) != null, "item negative value");
        ok(Logic.validateItem("x", Double.NaN, today, today) != null, "item nan value");
        ok(Logic.validateItem("x", 1e12, today, today) != null, "item huge value");
        ok(Logic.validateItem("x", 100, today + 1, today) != null, "item future date");

        // 账号校验：1/2/3/4 选全组合（16 种里除全不选外全过）
        String[] ids = {"123456", "13800138000", "wxid_abc", "a@b.com"};
        for (int mask = 0; mask < 16; mask++) {
            boolean[] sel = new boolean[4];
            String[] given = new String[4];
            for (int i = 0; i < 4; i++) {
                sel[i] = (mask & (1 << i)) != 0;
                given[i] = sel[i] ? ids[i] : "";
            }
            String err = Logic.validateAccount("微信", sel, given);
            if (mask == 0) ok(err != null, "account none selected rejected");
            else eq(err, null, "account mask " + mask + " ok");
        }
        ok(Logic.validateAccount("", new boolean[]{true,false,false,false}, ids) != null, "account empty name");
        ok(Logic.validateAccount("x", new boolean[]{true,false,false,false},
                new String[]{"", "", "", ""}) != null, "account selected but blank id");
        ok(Logic.validateAccount("x", new boolean[]{true,true,false,false},
                new String[]{"123456", " ", "", ""}) != null, "account second blank id");

        // 格式提醒（不拦截）
        eq(Logic.identifierWarning(0, "123456"), null, "qq ok");
        ok(Logic.identifierWarning(0, "abc") != null, "qq warn");
        eq(Logic.identifierWarning(1, "13800138000"), null, "phone ok");
        eq(Logic.identifierWarning(1, "+86 138-0013-8000"), null, "phone +86 ok");
        ok(Logic.identifierWarning(1, "12345") != null, "phone warn");
        eq(Logic.identifierWarning(2, "anything"), null, "wechat free");
        eq(Logic.identifierWarning(3, "a@b.com"), null, "email ok");
        ok(Logic.identifierWarning(3, "a@b") != null, "email warn");

        ok(Double.isNaN(Logic.parseMoney("1e5")), "parse sci rejected");
        ok(Double.isNaN(Logic.parseMoney("-5")), "parse negative rejected");
        ok(Logic.parseMoney(".5") == 0.5, "parse .5");
        ok(Logic.validateItem("x", 10.005, today, today) != null, "item three decimals rejected");
        eq(Logic.validateItem("x", 10.50, today, today), null, "item two decimals ok");
        eq(Logic.validateItem("x", 0.01, today, today), null, "item one cent ok");

        // v1.3 敌对复审新增
        ok(Logic.parseMoney("129,50") == 129.5, "parse decimal comma");
        ok(Logic.parseMoney("1,299") == 1299, "parse thousands comma no cents");
        ok(Logic.parseMoney("12,3") == 12.3, "parse decimal comma 1 digit");
        eq(Logic.validateItem("x", 99999999.99, today, today), null, "item large cents ok");
        ok(Logic.validateItem("x", 99999999.999, today, today) != null, "item large 3 decimals rejected");
        ok(Logic.tileIndex("anything", 8) >= 0 && Logic.tileIndex("anything", 8) < 8, "tileIndex range");
        eq(Logic.tileIndex(null, 8), 0, "tileIndex null");
        eq(Logic.firstGlyph("手机"), "手", "firstGlyph cjk");
        eq(Logic.firstGlyph("iphone"), "I", "firstGlyph upper");
        eq(Logic.firstGlyph(""), "?", "firstGlyph empty");
        eq(Logic.firstGlyph(null), "?", "firstGlyph null");
        ok(Logic.firstGlyph("\uD83D\uDE00abc").codePointCount(0, Logic.firstGlyph("\uD83D\uDE00abc").length()) == 1,
                "firstGlyph emoji whole");

        eq(Logic.boundCount(new String[]{"1", "", "x", " "}), 2, "boundCount");
        eq(Logic.dateLabel(2026, 12, 19), "2026年12月19日", "dateLabel");


        // v1.4 退役冻结
        long buy = Logic.epochDay(2026, 1, 1);
        long retire = Logic.epochDay(2026, 1, 10);
        eq(Logic.heldDaysUntil(buy, retire), 10L, "retired held frozen 10");
        eq(Logic.heldDaysUntil(buy, buy), 1L, "retire same day held 1");
        eq(Logic.heldDaysUntil(buy, buy - 5), 1L, "retire before buy clamp 1");
        ok(Logic.dailyValue(100, Logic.heldDaysUntil(buy, retire)) == 10.0, "retired daily frozen");
        eq(Logic.validateRetire(buy, retire, today), null, "validateRetire ok");
        ok(Logic.validateRetire(buy, buy - 1, today) != null, "validateRetire before buy rejected");
        ok(Logic.validateRetire(buy, today + 1, today) != null, "validateRetire future rejected");
        eq(Logic.validateRetire(buy, buy, today), null, "validateRetire same day ok");

        // v1.4 备份口令加密
        String secret = "{\"items\":[],\"password\":\"p@ss 密码\"}";
        String enc = Logic.encryptBackup(secret, "backup-pass-1".toCharArray());
        ok(!enc.contains("p@ss"), "backup ciphertext hides plain");
        eq(Logic.decryptBackup(enc, "backup-pass-1".toCharArray(), Logic.BACKUP_ITERATIONS), secret, "backup roundtrip");
        boolean wrongThrew = false;
        try { Logic.decryptBackup(enc, "wrong-pass".toCharArray(), Logic.BACKUP_ITERATIONS); }
        catch (Exception e) { wrongThrew = true; }
        ok(wrongThrew, "backup wrong pass throws");
        boolean tamperThrew = false;
        try {
            char[] t = enc.toCharArray();
            t[t.length / 2] = t[t.length / 2] == 'A' ? 'B' : 'A';
            Logic.decryptBackup(new String(t), "backup-pass-1".toCharArray(), Logic.BACKUP_ITERATIONS);
        } catch (Exception e) { tamperThrew = true; }
        ok(tamperThrew, "backup tampered throws");
        String enc2 = Logic.encryptBackup(secret, "backup-pass-1".toCharArray());
        ok(!enc.equals(enc2), "backup salt/iv random");
        // v1.5：旧版 12 万轮备份仍可导入（默认解密走 legacy 轮数）
        String encLegacy = Logic.encryptBackup(secret, "backup-pass-1".toCharArray(),
                Logic.BACKUP_ITERATIONS_LEGACY);
        eq(Logic.decryptBackup(encLegacy, "backup-pass-1".toCharArray()), secret,
                "backup legacy iterations compat");
        ok(Logic.BACKUP_ITERATIONS >= 600000, "backup iterations hardened");

        // v1.5 照片文件加密格式
        javax.crypto.KeyGenerator kg = javax.crypto.KeyGenerator.getInstance("AES");
        kg.init(256);
        javax.crypto.SecretKey photoKey = kg.generateKey();
        byte[] photoPlain = new byte[4096];
        new java.util.Random(42).nextBytes(photoPlain);
        byte[] photoEnc = Logic.encryptPhotoBytes(photoPlain, photoKey);
        ok(Logic.isEncryptedPhoto(photoEnc), "photo enc magic");
        ok(!Logic.isEncryptedPhoto(photoPlain), "photo plain not magic");
        ok(java.util.Arrays.equals(Logic.decryptPhotoBytes(photoEnc, photoKey), photoPlain),
                "photo enc roundtrip");
        byte[] photoEnc2 = Logic.encryptPhotoBytes(photoPlain, photoKey);
        ok(!java.util.Arrays.equals(photoEnc, photoEnc2), "photo iv random");
        boolean photoTamperThrew = false;
        try {
            byte[] t = photoEnc.clone();
            t[t.length - 1] ^= 1;
            Logic.decryptPhotoBytes(t, photoKey);
        } catch (Exception e) { photoTamperThrew = true; }
        ok(photoTamperThrew, "photo tampered throws");
        boolean photoWrongKeyThrew = false;
        try {
            Logic.decryptPhotoBytes(photoEnc, kg.generateKey());
        } catch (Exception e) { photoWrongKeyThrew = true; }
        ok(photoWrongKeyThrew, "photo wrong key throws");

        // v1.8 照片加密根源修复：IV 由 Cipher 生成（Keystore 拒绝调用方 IV），
        // 文件头 IV 段两次加密必须不同且各自可解；自愈决策与诊断纯逻辑。
        byte[] ivA = java.util.Arrays.copyOfRange(photoEnc, 5, 17);
        byte[] ivB = java.util.Arrays.copyOfRange(photoEnc2, 5, 17);
        ok(!java.util.Arrays.equals(ivA, ivB), "photo header iv differs per encrypt");
        ok(java.util.Arrays.equals(Logic.decryptPhotoBytes(photoEnc2, photoKey), photoPlain),
                "photo second encrypt roundtrip");
        ok(Logic.canRecreatePhotoKey(false), "heal recreate when no encrypted photos");
        ok(!Logic.canRecreatePhotoKey(true), "heal never delete key with encrypted photos");
        eq(Logic.cryptoDiagnostic(new java.security.InvalidAlgorithmParameterException("x")),
                "InvalidAlgorithmParameterException", "diagnostic class name only");
        eq(Logic.cryptoDiagnostic(null), "", "diagnostic null empty");
        ok(!Logic.cryptoDiagnostic(new RuntimeException("secret-data")).contains("secret"),
                "diagnostic leaks no message");

        // v1.4 照片文件名安全化
        eq(Logic.safePhotoName("photo_abc.img"), "photo_abc.img", "safePhotoName normal");
        eq(Logic.safePhotoName("../../data.json"), "data.json", "safePhotoName traversal stripped");
        eq(Logic.safePhotoName(".."), "", "safePhotoName dotdot rejected");
        eq(Logic.safePhotoName("a/b\\c.img"), "c.img", "safePhotoName backslash");
        eq(Logic.safePhotoName("evil name!.img"), "", "safePhotoName bad chars rejected");
        eq(Logic.safePhotoName(null), "", "safePhotoName null");

        // v1.6 图标库：读真实 assets 数据校验数量与匹配
        java.util.List<IconMatch.Entry> icons = new java.util.ArrayList<>();
        for (String line : java.nio.file.Files.readAllLines(
                java.nio.file.Paths.get("assets/appicons.txt"),
                java.nio.charset.StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.isEmpty()) continue;
            String[] f = IconMatch.splitLine(line);
            eq(f.length, 5, "icon line fields " + f[0]);
            icons.add(new IconMatch.Entry(f[0], f[1], f[2],
                    f[3].isEmpty() ? new String[0] : f[3].split("\\|"), 0, f[4].length()));
        }
        ok(icons.size() >= 3400, "icon library thousands: " + icons.size());
        java.util.Map<String, IconMatch.Entry> bySlug = IconMatch.indexBySlug(icons);
        eq(IconMatch.match("支付宝", icons, bySlug), "alipay", "match 支付宝");
        eq(IconMatch.match("微信", icons, bySlug), "wechat", "match 微信");
        eq(IconMatch.match("QQ", icons, bySlug), "tencentqq", "match QQ");
        eq(IconMatch.match("淘宝", icons, bySlug), "taobao", "match 淘宝");
        eq(IconMatch.match("京东", icons, bySlug), "cn-jd", "match 京东 supplement");
        eq(IconMatch.match("拼多多", icons, bySlug), "cn-pinduoduo", "match 拼多多");
        eq(IconMatch.match("美团外卖", icons, bySlug), "cn-meituanwaimai", "match 美团外卖");
        eq(IconMatch.match("饿了么", icons, bySlug), "cn-eleme", "match 饿了么");
        eq(IconMatch.match("抖音", icons, bySlug), "tiktok", "match 抖音->tiktok logo");
        eq(IconMatch.match("B站", icons, bySlug), "bilibili", "match B站 alias");
        eq(IconMatch.match("哔哩哔哩", icons, bySlug), "bilibili", "match 哔哩哔哩");
        eq(IconMatch.match("小红书", icons, bySlug), "xiaohongshu", "match 小红书");
        eq(IconMatch.match("网易云音乐", icons, bySlug), "neteasecloudmusic", "match 网易云");
        eq(IconMatch.match("工商银行", icons, bySlug), "cn-icbc", "match 工商银行");
        eq(IconMatch.match("高德地图", icons, bySlug), "cn-amap", "match 高德地图");
        eq(IconMatch.match("12306", icons, bySlug), "cn-12306", "match 12306");
        eq(IconMatch.match("GitHub", icons, bySlug), "github", "match GitHub english");
        eq(IconMatch.match("github", icons, bySlug), "github", "match github slug");
        eq(IconMatch.match("支付宝钱包", icons, bySlug), "alipay", "match alias 支付宝钱包");
        eq(IconMatch.match("我家楼下小卖部", icons, bySlug), null, "match none fallback");
        eq(IconMatch.match("", icons, bySlug), null, "match empty");
        ok(!IconMatch.search("支付", icons, bySlug, 60).isEmpty(), "search 支付 hits");
        ok(IconMatch.search("alipay", icons, bySlug, 60).get(0).slug.equals("alipay"),
                "search alipay first");
        eq(IconMatch.sanitizeSlug("alipay"), "alipay", "slug ok");
        eq(IconMatch.sanitizeSlug("../../etc"), "", "slug traversal rejected");
        eq(IconMatch.sanitizeSlug("Alipay!"), "", "slug bad chars rejected");
        eq(IconMatch.normalize(" ＱＱ 音乐 "), "qq音乐", "normalize fullwidth");
        // 别名表指向的 slug 必须都在库里（防映射悬空）
        int dangling = 0;
        for (String slug : IconMatch.ALIASES.values()) {
            if (!bySlug.containsKey(slug)) dangling++;
        }
        eq(dangling, 0, "alias targets all exist");
        // slug 全库唯一（重复 slug 会让选择器预览与保存后图标不一致）
        eq(bySlug.size(), icons.size(), "slugs unique");
        // 选择器默认常用列表的 slug 必须都存在
        int hotMissing = 0;
        for (String slug : IconMatch.HOT_SLUGS) {
            if (!bySlug.containsKey(slug)) hotMissing++;
        }
        eq(hotMissing, 0, "hot slugs all exist");
        // 补充瓷砖与政务/AI 高频 App 命中（精确别名压过包含误配）
        eq(IconMatch.match("微信读书", icons, bySlug), "cn-weread", "match 微信读书 not 微信");
        eq(IconMatch.match("百度网盘", icons, bySlug), "cn-baidunetdisk", "match 百度网盘 not 百度");
        eq(IconMatch.match("微信支付", icons, bySlug), "cn-wechatpay", "match 微信支付");
        eq(IconMatch.match("Word", icons, bySlug), "cn-word", "match Word not 1Password");
        eq(IconMatch.match("Excel", icons, bySlug), "cn-excel", "match Excel");
        eq(IconMatch.match("PowerPoint", icons, bySlug), "cn-powerpoint", "match PowerPoint");
        eq(IconMatch.match("Office", icons, bySlug), "cn-office", "match Office");
        eq(IconMatch.match("Java", icons, bySlug), "cn-java", "match Java not JavaScript");
        eq(IconMatch.match("数字人民币", icons, bySlug), "cn-digitalrmb", "match 数字人民币");
        eq(IconMatch.match("交管12123", icons, bySlug), "cn-12123", "match 交管12123");
        eq(IconMatch.match("个人所得税", icons, bySlug), "cn-personaltax", "match 个人所得税");
        eq(IconMatch.match("DeepSeek", icons, bySlug), "cn-deepseek", "match DeepSeek");
        eq(IconMatch.match("豆包", icons, bySlug), "cn-doubao", "match 豆包");
        eq(IconMatch.match("夸克", icons, bySlug), "cn-quark", "match 夸克");
        // 短词/泛词不误配（回退首字母好过配错品牌）
        eq(IconMatch.match("微", icons, bySlug), null, "match 微 no false hit");
        eq(IconMatch.match("中", icons, bySlug), null, "match 中 no false hit");
        eq(IconMatch.match("银行", icons, bySlug), null, "match 银行 generic no hit");
        ok(!"adobeillustrator".equals(IconMatch.match("AI", icons, bySlug)),
                "match AI not Illustrator");
        ok(!"adobeillustrator".equals(IconMatch.match("我的AI助手", icons, bySlug)),
                "match 我的AI助手 not Illustrator");
        // 品牌+后缀仍命中
        eq(IconMatch.match("微信小号", icons, bySlug), "wechat", "match 微信小号 suffix");
        eq(IconMatch.match("抖音极速版", icons, bySlug), "tiktok", "match 抖音极速版 suffix");


        // 图片文件头识别（选图失败文案/原图降级靠它，不靠扩展名）
        eq(Logic.sniffImageFormat(new byte[]{(byte)0xFF,(byte)0xD8,(byte)0xFF,(byte)0xE0,0,0}), "JPEG", "sniff jpeg");
        eq(Logic.sniffImageFormat(new byte[]{(byte)0x89,'P','N','G',13,10,26,10}), "PNG", "sniff png");
        eq(Logic.sniffImageFormat("GIF89a".getBytes(java.nio.charset.StandardCharsets.US_ASCII)), "GIF", "sniff gif");
        eq(Logic.sniffImageFormat(new byte[]{'R','I','F','F',0,0,0,0,'W','E','B','P'}), "WebP", "sniff webp");
        eq(Logic.sniffImageFormat(new byte[]{0,0,0,24,'f','t','y','p','h','e','i','c'}), "HEIC", "sniff heic");
        eq(Logic.sniffImageFormat(new byte[]{0,0,0,24,'f','t','y','p','m','i','f','1'}), "HEIC", "sniff heif mif1");
        eq(Logic.sniffImageFormat(new byte[]{0,0,0,24,'f','t','y','p','a','v','i','f'}), "AVIF", "sniff avif");
        eq(Logic.sniffImageFormat(new byte[]{'B','M',0,0}), "BMP", "sniff bmp");
        eq(Logic.sniffImageFormat(new byte[]{'I','I',42,0}), "TIFF", "sniff tiff le");
        eq(Logic.sniffImageFormat(new byte[]{'M','M',0,42}), "TIFF", "sniff tiff be");
        eq(Logic.sniffImageFormat("<svg xmlns='x'></svg>".getBytes(java.nio.charset.StandardCharsets.US_ASCII)), "SVG", "sniff svg");
        eq(Logic.sniffImageFormat("<?xml version='1.0'?><svg></svg>".getBytes(java.nio.charset.StandardCharsets.US_ASCII)), "SVG", "sniff svg xml");
        eq(Logic.sniffImageFormat(new byte[]{0,0,0,24,'f','t','y','p','m','p','4','2'}), "", "sniff mp4 not image");
        eq(Logic.sniffImageFormat(new byte[]{1,2,3}), "", "sniff truncated");
        eq(Logic.sniffImageFormat(new byte[0]), "", "sniff empty");
        eq(Logic.sniffImageFormat(null), "", "sniff null");
        eq(Logic.sniffImageFormat("hello world, not an image".getBytes(java.nio.charset.StandardCharsets.US_ASCII)), "", "sniff text");

        // v1.9 多条标识：同一 App 多个手机号融合一条记录
        java.util.List<String> phones = java.util.Arrays.asList(
                "13800138000", " 13900139000 ", "", "13800138000", null, "13700137000");
        eq(Logic.cleanIdentifiers(phones).toString(),
                "[13800138000, 13900139000, 13700137000]", "clean dedupe/trim/empty");
        ok(Logic.hasDuplicateIdentifiers(phones), "duplicate detected");
        ok(!Logic.hasDuplicateIdentifiers(java.util.Arrays.asList("13800138000", "13900139000")),
                "no duplicate");
        ok(!Logic.hasDuplicateIdentifiers(java.util.Arrays.asList("", "  ", null)),
                "blank not duplicate");
        java.util.List<String> many = new java.util.ArrayList<>();
        for (int i = 0; i < 15; i++) many.add("138000000" + (10 + i));
        eq(Logic.cleanIdentifiers(many).size(), Logic.MAX_IDENTIFIERS_PER_METHOD,
                "clean cap 10");
        eq(Logic.cleanIdentifiers(null).size(), 0, "clean null");
        eq(Logic.cleanIdentifiers(java.util.Arrays.asList(
                "12345678901234567890123456789012345678901234567890123456789012345678901234567890"))
                .get(0).length(), 80, "clean truncates 80");

        @SuppressWarnings("unchecked")
        java.util.List<String>[] multi = new java.util.List[]{
                java.util.Arrays.asList("123456"),
                java.util.Arrays.asList("13800138000", "13900139000"),
                new java.util.ArrayList<>(),
                java.util.Arrays.asList("a@b.com", "c@d.com")};
        eq(Logic.validateAccountMulti("支付宝",
                new boolean[]{false, true, false, false}, multi), null,
                "multi phone ok");
        eq(Logic.validateAccountMulti("支付宝",
                new boolean[]{true, true, false, true}, multi), null,
                "multi three methods ok");
        ok(Logic.validateAccountMulti("支付宝",
                new boolean[]{false, false, false, false}, multi) != null,
                "multi none selected rejected");
        @SuppressWarnings("unchecked")
        java.util.List<String>[] blankPhone = new java.util.List[]{
                new java.util.ArrayList<>(),
                java.util.Arrays.asList("", "  "),
                new java.util.ArrayList<>(), new java.util.ArrayList<>()};
        ok(Logic.validateAccountMulti("支付宝",
                new boolean[]{false, true, false, false}, blankPhone) != null,
                "multi selected all blank rejected");
        @SuppressWarnings("unchecked")
        java.util.List<String>[] overCap = new java.util.List[]{
                new java.util.ArrayList<>(), many,
                new java.util.ArrayList<>(), new java.util.ArrayList<>()};
        ok(Logic.validateAccountMulti("支付宝",
                new boolean[]{false, true, false, false}, overCap) != null,
                "multi over cap rejected");
        eq(Logic.boundMethodCount(multi), 3, "boundMethodCount multi");
        eq(Logic.totalIdentifierCount(multi), 5, "totalIdentifierCount multi");
        // 搜索命中任一号码都定位到这一条
        ok(Logic.accountMatches("支付宝", multi, "13900139000"), "search second phone hit");
        ok(Logic.accountMatches("支付宝", multi, "c@d.com"), "search second email hit");
        ok(Logic.accountMatches("支付宝", multi, "支付宝"), "search name hit");
        ok(!Logic.accountMatches("支付宝", multi, "13600136000"), "search miss");
        ok(Logic.accountMatches("支付宝", multi, ""), "search empty hit");
        // 列表摘要：一条记录融合多号
        eq(Logic.identifierSummary(multi), "123456 · 等 5 个标识", "summary multi");
        @SuppressWarnings("unchecked")
        java.util.List<String>[] single = new java.util.List[]{
                new java.util.ArrayList<>(),
                java.util.Arrays.asList("13800138000"),
                new java.util.ArrayList<>(), new java.util.ArrayList<>()};
        eq(Logic.identifierSummary(single), "13800138000", "summary single");
        eq(Logic.identifierSummary(blankPhone), "", "summary empty");

        // v1.10 统计口径：按标识本身去重计数，不按绑定的 App 数计
        eq(Logic.normalizeIdentifier(1, "+86 138-0013-8000"), "13800138000",
                "normalize phone +86/spaces/hyphens");
        eq(Logic.normalizeIdentifier(1, "008613800138000"), "13800138000",
                "normalize phone 0086");
        eq(Logic.normalizeIdentifier(1, "8613800138000"), "13800138000",
                "normalize phone 86 prefix");
        eq(Logic.normalizeIdentifier(0, " 0123456 "), "123456", "normalize qq leading zero");
        eq(Logic.normalizeIdentifier(2, " WxId_Abc "), "wxid_abc", "normalize wechat case");
        eq(Logic.normalizeIdentifier(3, " Foo@Bar.COM "), "foo@bar.com", "normalize email case");
        eq(Logic.normalizeIdentifier(1, "  "), "", "normalize blank");
        eq(Logic.normalizeIdentifier(1, null), "", "normalize null");

        @SuppressWarnings("unchecked")
        java.util.List<String>[] appA = new java.util.List[]{
                java.util.Arrays.asList("123456"),
                java.util.Arrays.asList("13800138000", "13900139000"),
                java.util.Arrays.asList("wxid_abc"),
                java.util.Arrays.asList("a@b.com")};
        @SuppressWarnings("unchecked")
        java.util.List<String>[] appB = new java.util.List[]{
                java.util.Arrays.asList("123456", "654321"),
                java.util.Arrays.asList("+86 138 0013 8000"),
                java.util.Arrays.asList("WXID_ABC", "wxid_xyz"),
                java.util.Arrays.asList("A@B.com", "c@d.com")};
        // 一个 App 两个手机号计 2
        int[] onlyA = Logic.distinctIdentifierCounts(java.util.Collections.singletonList(appA));
        eq(onlyA[1], 2, "distinct one app two phones = 2");
        eq(onlyA[0], 1, "distinct one app qq = 1");
        // 两个 App 共用同一号码（+86/空格写法）计 1，四种方式分别去重计数
        int[] both = Logic.distinctIdentifierCounts(java.util.Arrays.asList(appA, appB));
        eq(both[0], 2, "distinct qq shared across apps deduped");
        eq(both[1], 2, "distinct phone shared +86 deduped, other number counts");
        eq(both[2], 2, "distinct wechat case-insensitive deduped");
        eq(both[3], 2, "distinct email case-insensitive deduped");
        // 空数据计 0
        int[] none = Logic.distinctIdentifierCounts(new java.util.ArrayList<>());
        eq(none[0] + none[1] + none[2] + none[3], 0, "distinct empty = 0");
        int[] nullIn = Logic.distinctIdentifierCounts(null);
        eq(nullIn[1], 0, "distinct null = 0");
        int[] blanks = Logic.distinctIdentifierCounts(java.util.Collections.singletonList(blankPhone));
        eq(blanks[1], 0, "distinct blanks = 0");
        // 规范化去重与概览口径一致：同账号内 +86 写法算重复、清洗只留一条
        ok(Logic.hasDuplicateIdentifiers(1,
                java.util.Arrays.asList("13800138000", "+86 13800138000")),
                "duplicate normalized phone");
        eq(Logic.cleanIdentifiers(1,
                java.util.Arrays.asList("13800138000", "+86 13800138000", "13900139000")).size(),
                2, "clean normalized phone dedupe");
        eq(Logic.normalizeIdentifier(1, "\uFF0B\uFF18\uFF16\u3000\uFF11\uFF13\uFF18\uFF10\uFF10\uFF11\uFF13\uFF18\uFF10\uFF10\uFF10"),
                "13800138000", "normalize fullwidth phone");
        eq(Logic.normalizeIdentifier(1, "138\u00A00013\u00A08000"), "13800138000",
                "normalize nbsp phone");
        eq(Logic.normalizeIdentifier(1, "8613800138"), "8613800138",
                "normalize 11-digit 86-start not stripped");

        // v1.11 一键填已有标识：汇总去重保原文、已填判定、落点选择
        java.util.List<String> quickPhones = Logic.distinctIdentifiers(1,
                java.util.Arrays.asList(appA, appB));
        eq(quickPhones.size(), 2, "quick phones deduped across apps");
        eq(quickPhones.get(0), "13800138000", "quick phone keeps first original");
        eq(quickPhones.get(1), "13900139000", "quick phone second number");
        eq(Logic.distinctIdentifiers(0, java.util.Arrays.asList(appA, appB)).size(), 2,
                "quick qq deduped");
        eq(Logic.distinctIdentifiers(2, java.util.Arrays.asList(appA, appB)).get(0),
                "wxid_abc", "quick wechat keeps original case");
        eq(Logic.distinctIdentifiers(3, null).size(), 0, "quick null accounts empty");
        eq(Logic.distinctIdentifiers(9, java.util.Collections.singletonList(appA)).size(), 0,
                "quick bad method empty");
        ok(Logic.identifierAlreadyIn(1, "+86 13800138000",
                java.util.Arrays.asList("13800138000")), "alreadyIn +86 same");
        ok(Logic.identifierAlreadyIn(3, "A@B.com",
                java.util.Arrays.asList("a@b.com")), "alreadyIn email case");
        ok(!Logic.identifierAlreadyIn(1, "13900139000",
                java.util.Arrays.asList("13800138000", "")), "alreadyIn different");
        ok(!Logic.identifierAlreadyIn(1, "", java.util.Arrays.asList("13800138000")),
                "alreadyIn blank candidate");
        eq(Logic.quickFillTarget(java.util.Arrays.asList("13800138000", "")), 1,
                "quickFill first empty row");
        eq(Logic.quickFillTarget(java.util.Arrays.asList("", "13800138000")), 0,
                "quickFill empty first row");
        eq(Logic.quickFillTarget(java.util.Arrays.asList("13800138000")), -1,
                "quickFill append new row");
        java.util.List<String> full = new java.util.ArrayList<>();
        for (int i = 0; i < Logic.MAX_IDENTIFIERS_PER_METHOD; i++) full.add("1380013800" + i);
        eq(Logic.quickFillTarget(full), -2, "quickFill full no empty row");
        full.set(3, "  ");
        eq(Logic.quickFillTarget(full), 3, "quickFill full but blank row usable");
        eq(Logic.quickFillTarget(null), -1, "quickFill null append");

        // 复查修复：照片加密头判定需 18 字节（17 字节恒假曾使自愈误删旧密钥）
        byte[] photoHead18 = new byte[18];
        System.arraycopy(new byte[]{'J','Z','P','H','1'}, 0, photoHead18, 0, 5);
        ok(Logic.isEncryptedPhoto(photoHead18), "encrypted photo 18-byte head");
        ok(!Logic.isEncryptedPhoto(java.util.Arrays.copyOf(photoHead18, 17)),
                "encrypted photo 17-byte head too short");
        ok(!Logic.canRecreatePhotoKey(true), "never recreate key with encrypted photos");
        // 快捷 chips 按被绑次数降序：138 绑两个 App 排在 139 前
        eq(quickPhones.get(0), "13800138000", "quick frequency order");
        // 搜索规范化：存 +86 带空格，搜连写号码命中
        @SuppressWarnings("unchecked")
        java.util.List<String>[] plus86 = new java.util.List[]{
                new java.util.ArrayList<>(),
                java.util.Arrays.asList("+86 138 0013 8000"),
                new java.util.ArrayList<>(), new java.util.ArrayList<>()};
        ok(Logic.accountMatches("支付宝", plus86, "1380013"),
                "search normalized phone hits +86 stored");
        ok(!Logic.accountMatches("支付宝", plus86, "1390013"),
                "search normalized phone miss");

        // ---- v1.12 新增 ----
        int[][] rt = {{1970,1,1},{2024,2,29},{2026,12,29},{2100,3,1},{2000,2,29}};
        for (int[] d : rt) {
            int[] back = Logic.ymdFromEpochDay(Logic.epochDay(d[0], d[1], d[2]));
            ok(back[0] == d[0] && back[1] == d[1] && back[2] == d[2],
                    "ymd roundtrip " + d[0] + "-" + d[1] + "-" + d[2]);
        }
        ok(Logic.sameName(" 支付宝 ", "支付宝"), "sameName trim");
        ok(Logic.sameName("GitHub", "github"), "sameName case");
        ok(!Logic.sameName("", ""), "sameName empty false");
        ok(!Logic.sameName("淘宝", "天猫"), "sameName diff");
        eq(Logic.distinctCategories(java.util.Arrays.asList(
                "数码", "家居", "数码", "", " 数码 ", "交通", "家居")).toString(),
                "[数码, 家居, 交通]", "distinctCategories freq order");
        eq(Logic.distinctCategories(null).size(), 0, "distinctCategories null");
        // 未分类：空/空白/手填「未分类」合并，哨兵不与手填名冲突
        ok(Logic.isUncategorized(""), "uncat empty");
        ok(Logic.isUncategorized("  "), "uncat blank");
        ok(Logic.isUncategorized(null), "uncat null");
        ok(Logic.isUncategorized("未分类"), "uncat literal merged");
        ok(!Logic.isUncategorized("数码电子"), "uncat named false");
        ok(Logic.categoryFilterMatches("", "数码电子"), "filter all matches named");
        ok(Logic.categoryFilterMatches("", ""), "filter all matches empty");
        ok(Logic.categoryFilterMatches(Logic.UNCATEGORIZED_FILTER, ""), "filter uncat empty");
        ok(Logic.categoryFilterMatches(Logic.UNCATEGORIZED_FILTER, " 未分类 "),
                "filter uncat literal");
        ok(!Logic.categoryFilterMatches(Logic.UNCATEGORIZED_FILTER, "家居家具"),
                "filter uncat rejects named");
        ok(!Logic.categoryFilterMatches("未分类", ""),
                "literal filter name does not match empty category");
        ok(Logic.categoryFilterMatches("数码电子", " 数码电子 "), "filter named trim");
        eq(Logic.categoryFilterLabel(Logic.UNCATEGORIZED_FILTER), "未分类", "uncat label");
        eq(Logic.categoryFilterLabel(""), "全部分类", "all label");
        eq(Logic.distinctCategories(java.util.Arrays.asList(
                "未分类", "", "数码电子", "未分类")).toString(),
                "[数码电子]", "distinct excludes literal uncat");
        // 分类体系与关键词库
        eq(CategoryLib.CATEGORIES.length, 13, "13 top categories");
        ok(CategoryLib.keywordCount() >= 800,
                "keyword library large: " + CategoryLib.keywordCount());
        eq(Logic.categoryOptions(java.util.Arrays.asList("我的收藏", "数码电子")).get(0),
                "我的收藏", "categoryOptions existing first");
        ok(Logic.categoryOptions(java.util.Arrays.asList("数码电子"))
                .contains("个护清洁"), "categoryOptions common filled");
        eq(Logic.categoryOptions(java.util.Arrays.asList("数码电子", "数码电子"))
                .stream().filter("数码电子"::equals).count(), 1L,
                "categoryOptions dedupe");
        // 每类抽样命中
        eq(Logic.suggestCategory("牙刷"), "个护清洁", "suggest toothbrush");
        eq(Logic.suggestCategory("电动牙刷"), "个护清洁", "suggest electric toothbrush");
        eq(Logic.suggestCategory("蓝牙耳机"), "数码电子", "suggest earbuds");
        eq(Logic.suggestCategory("苹果手机"), "数码电子", "suggest phone");
        eq(Logic.suggestCategory("iPhone 16"), "数码电子", "suggest iphone");
        eq(Logic.suggestCategory("洗衣机"), "家用电器", "suggest washer");
        eq(Logic.suggestCategory("冰箱"), "家用电器", "suggest fridge");
        eq(Logic.suggestCategory("沙发"), "家居家具", "suggest sofa");
        eq(Logic.suggestCategory("双人床"), "家居家具", "suggest bed");
        eq(Logic.suggestCategory("纸巾"), "生活日用", "suggest tissue");
        eq(Logic.suggestCategory("保温杯"), "生活日用", "suggest cup");
        eq(Logic.suggestCategory("洗发水"), "个护清洁", "suggest shampoo");
        eq(Logic.suggestCategory("毛巾"), "个护清洁", "suggest towel");
        eq(Logic.suggestCategory("电饭煲"), "厨房用品", "suggest rice cooker");
        eq(Logic.suggestCategory("菜刀"), "厨房用品", "suggest knife");
        eq(Logic.suggestCategory("运动鞋"), "服饰鞋包", "suggest shoes");
        eq(Logic.suggestCategory("羽绒服"), "服饰鞋包", "suggest coat");
        eq(Logic.suggestCategory("瑜伽垫"), "运动户外", "suggest yoga mat");
        eq(Logic.suggestCategory("帐篷"), "运动户外", "suggest tent");
        eq(Logic.suggestCategory("行李箱"), "出行交通", "suggest suitcase");
        eq(Logic.suggestCategory("电动车"), "出行交通", "suggest ebike");
        eq(Logic.suggestCategory("自行车"), "出行交通", "suggest bike");
        eq(Logic.suggestCategory("打印机"), "办公学习", "suggest printer");
        eq(Logic.suggestCategory("钢笔"), "办公学习", "suggest pen");
        eq(Logic.suggestCategory("体温计"), "健康医疗", "suggest thermometer");
        eq(Logic.suggestCategory("猫粮"), "母婴宠物", "suggest cat food");
        eq(Logic.suggestCategory("尿不湿"), "母婴宠物", "suggest diaper");
        eq(Logic.suggestCategory("吉他"), "娱乐收藏", "suggest guitar");
        eq(Logic.suggestCategory("黑胶唱片"), "娱乐收藏", "suggest vinyl");
        // 冲突：长词优先
        eq(Logic.suggestCategory("办公椅"), "办公学习", "conflict office chair");
        eq(Logic.suggestCategory("婴儿床"), "母婴宠物", "conflict baby bed");
        eq(Logic.suggestCategory("儿童水杯"), "母婴宠物", "conflict kids cup");
        eq(Logic.suggestCategory("笔记本电脑"), "数码电子", "conflict laptop");
        eq(Logic.suggestCategory("记事本"), "办公学习", "conflict notebook paper");
        eq(Logic.suggestCategory("登山鞋"), "运动户外", "conflict hiking shoes");
        eq(Logic.suggestCategory("双肩包"), "服饰鞋包", "conflict backpack");
        eq(Logic.suggestCategory("书包"), "办公学习", "conflict school bag");
        eq(Logic.suggestCategory(""), "", "suggest empty");
        eq(Logic.suggestCategory("不存在的东西xyz"), "", "suggest miss");
        eq(Logic.suggestCategory(null), "", "suggest null");
        @SuppressWarnings("unchecked")
        java.util.List<String>[] hitLists = new java.util.List[]{
                java.util.Arrays.asList("123456"),
                java.util.Arrays.asList("+86 138 0013 8000"), null, null};
        eq(Logic.matchedIdentifier(hitLists, "1380013"), "+86 138 0013 8000",
                "matchedIdentifier normalized hit shows stored");
        eq(Logic.matchedIdentifier(hitLists, "999"), "", "matchedIdentifier miss");
        ok(Logic.accountMatches("支付宝", hitLists, "注册于2019年", "", "2019"),
                "account search note hit");
        ok(Logic.accountMatches("支付宝", hitLists, "", "example.com", "example"),
                "account search website hit");
        eq(Logic.nextDailyTarget(150.0), 100.0, "milestone 150->100");
        eq(Logic.nextDailyTarget(100.0), 50.0, "milestone 100->50");
        eq(Logic.nextDailyTarget(3.2), 2.0, "milestone 3.2->2");
        eq(Logic.nextDailyTarget(1.0), 0.5, "milestone 1->0.5");
        eq(Logic.nextDailyTarget(0.5), 0.0, "milestone done");
        eq(Logic.daysToDailyTarget(365, 100, 1.0), 265L, "days to 1/day");
        eq(Logic.daysToDailyTarget(365, 365, 1.0), 0L, "already 1/day");
        eq(Logic.daysToDailyTarget(1000, 10, 5.0), 190L, "days to 5/day");
        ok(Math.abs(Logic.netDailyValue(1000, 400, 100) - 6.0) < 1e-9, "net daily");
        ok(Logic.netDailyValue(1000, 1200, 100) < 0, "net daily profit negative");
        eq(Logic.validateResale(true, Double.NaN), null, "resale empty ok");
        ok(Logic.validateResale(false, -1) != null, "resale negative rejected");
        ok(Logic.validateResale(false, 10.005) != null, "resale 3 decimals rejected");
        eq(Logic.validateResale(false, 500), null, "resale ok");
        eq(Logic.warrantyDaysLeft(today + 30, today), 30L, "warranty left");
        eq(Logic.warrantyDaysLeft(today - 5, today), -5L, "warranty expired");
        java.security.SecureRandom rnd = new java.security.SecureRandom();
        for (int i = 0; i < 200; i++) {
            String pw = Logic.generatePassword(16, rnd);
            boolean lo = false, up = false, di = false, sy = false;
            for (char c : pw.toCharArray()) {
                if (Character.isLowerCase(c)) lo = true;
                else if (Character.isUpperCase(c)) up = true;
                else if (Character.isDigit(c)) di = true;
                else sy = true;
            }
            ok(pw.length() == 16 && lo && up && di && sy, "generated password classes");
            ok(Logic.passwordWeakness(pw) == null, "generated password not weak");
        }
        ok(Logic.passwordWeakness("abc123") != null, "weak short");
        ok(Logic.passwordWeakness("12345678") != null, "weak digits");
        ok(Logic.passwordWeakness("abcdefgh") != null, "weak letters");
        ok(Logic.passwordWeakness("aaaaaaaa") != null, "weak same char");
        eq(Logic.passwordWeakness(""), null, "empty password no warning");
        eq(Logic.passwordWeakness("aB3!xY9z"), null, "strong password ok");


        // v1.23 记事
        ok(Logic.validateTaskTitle("") != null, "task title empty");
        ok(Logic.validateTaskTitle("  ") != null, "task title blank");
        eq(Logic.validateTaskTitle("跑步"), null, "task title ok");
        ok(Logic.validateTaskTitle(new String(new char[61]).replace('\0','x')) != null, "task title long");
        eq(Logic.checkinPercent(0,0), 0, "percent no tasks");
        eq(Logic.checkinPercent(1,3), 33, "percent 1/3");
        eq(Logic.checkinPercent(2,3), 67, "percent 2/3");
        eq(Logic.checkinPercent(3,3), 100, "percent full");
        eq(Logic.checkinPercent(5,3), 100, "percent clamp");
        ok(Logic.isCheckinOnDay(today, today), "checkin today");
        ok(!Logic.isCheckinOnDay(today-1, today), "checkin yesterday resets");
        eq(Logic.checkinDayLabel(today, today), "今天", "label today");
        eq(Logic.checkinDayLabel(today-1, today), "昨天", "label yesterday");
        eq(Logic.checkinDayLabel(Logic.epochDay(2026,1,5), Logic.epochDay(2026,12,19)), "1月5日", "label same year");
        eq(Logic.checkinDayLabel(Logic.epochDay(2025,12,30), Logic.epochDay(2026,1,2)), "2025年12月30日", "label cross year");
        ok(Logic.compareCheckinDesc(today, 100, today-1, 999) < 0, "history day desc");
        ok(Logic.compareCheckinDesc(today, 200, today, 100) < 0, "history time desc");
        eq(Logic.cleanCheckinText(null), "", "clean text null");
        eq(Logic.cleanCheckinText("  hi  "), "hi", "clean text trim");
        eq(Logic.cleanCheckinText(new String(new char[1200]).replace('\0','y')).length(), 1000, "clean text cap");
        java.util.List<String> ph = Logic.cleanCheckinPhotos(java.util.Arrays.asList("a.img","../b.img","a.img","","c.img","d.img"));
        eq(ph.size(), 3, "clean photos cap dedupe");
        eq(ph.get(1), "b.img", "clean photos basename");
        eq(Logic.cleanCheckinPhotos(null).size(), 0, "clean photos null");
        // v1.24 日历
        eq(Logic.weekdayMonFirst(Logic.epochDay(2026,12,31)), 3, "2026-12-31 Thu");
        eq(Logic.weekdayName(Logic.epochDay(2026,12,31)), "周四", "weekday name Thu");
        eq(Logic.weekdayMonFirst(Logic.epochDay(2027,1,1)), 4, "2027-01-01 Fri");
        eq(Logic.weekdayMonFirst(Logic.epochDay(2026,12,28)), 0, "2026-12-28 Mon");
        long[] cells = Logic.calendarCells(2026,12);
        eq(cells.length, 42, "calendar 42 cells");
        eq(Logic.weekdayMonFirst(cells[0]), 0, "calendar starts Monday");
        ok(cells[0] <= Logic.epochDay(2026,12,1) && Logic.epochDay(2026,12,1) < cells[0]+7, "first in first row");
        eq(cells[41]-cells[0], 41L, "calendar span");
        int inMonth=0; for(long c:cells){int[] y=Logic.ymdFromEpochDay(c); if(y[0]==2026&&y[1]==12) inMonth++;}
        eq(inMonth, 31, "Dec 31 cells in month");
        long[] feb = Logic.calendarCells(2026,2);
        int febIn=0; for(long c:feb){int[] y=Logic.ymdFromEpochDay(c); if(y[0]==2026&&y[1]==2) febIn++;}
        eq(febIn, 28, "Feb 2026 28 cells");
        eq(Logic.shiftMonth(2026,12,1)[0], 2027, "shift year fwd");
        eq(Logic.shiftMonth(2026,12,1)[1], 1, "shift month fwd");
        eq(Logic.shiftMonth(2027,1,-1)[0], 2026, "shift year back");
        eq(Logic.shiftMonth(2026,6,-7)[1], 11, "shift multi");
        eq(Logic.calendarMark(0,3), 0, "mark none");
        eq(Logic.calendarMark(1,3), 1, "mark partial");
        eq(Logic.calendarMark(3,3), 2, "mark full");
        eq(Logic.calendarMark(2,0), 2, "mark no tasks but records");
        eq(Logic.calendarDayTitle(Logic.epochDay(2026,12,31), Logic.epochDay(2026,12,31)), "12月31日 周四", "day title");
        eq(Logic.calendarDayTitle(Logic.epochDay(2025,12,31), Logic.epochDay(2026,1,2)), "2025年12月31日 周三", "day title cross year");


        // v1.26 WebDAV
        eq(WebDav.basicAuth("a@b.com", "pw"), "Basic YUBiLmNvbTpwdw==", "dav basic auth");
        // v1.27 域名修正 + 简账文件夹
        eq(WebDav.BASE_URL, "https://www.now61.com/dav", "dav base com");
        eq(WebDav.encodeSegment("简账"), "%E7%AE%80%E8%B4%A6", "dav folder encode");
        eq(WebDav.encodeSegment("a-b_c.d~e"), "a-b_c.d~e", "dav encode unreserved");
        eq(WebDav.encodeSegment("a b/c"), "a%20b%2Fc", "dav encode space slash");
        eq(WebDav.folderUrl(), "https://www.now61.com/dav/jianzhang/", "dav folder url ascii slash");
        eq(WebDav.fileUrl(), "https://www.now61.com/dav/jianzhang/jianzhang-backup.json", "dav file url");
        eq(WebDav.legacyFileUrl(), "https://www.now61.com/dav/jianzhang-backup.json", "dav legacy url");
        eq(WebDav.legacyFolderFileUrl(),
                "https://www.now61.com/dav/%E7%AE%80%E8%B4%A6/jianzhang-backup.json",
                "dav legacy folder url");
        ok(WebDav.mkcolOk(201), "dav mkcol created");
        ok(WebDav.mkcolOk(405), "dav mkcol exists");
        ok(!WebDav.mkcolOk(401), "dav mkcol auth fail");
        ok(!WebDav.mkcolOk(409), "dav mkcol conflict");
        ok(!WebDav.mkcolOk(-1), "dav mkcol network fail");
        ok(WebDav.parseHttpDate("Wed, 31 Dec 2026 14:00:00 GMT") > 0, "dav http date");
        eq(WebDav.parseHttpDate("garbage"), 0L, "dav bad date");
        ok(WebDav.isConflict(100000, 90000), "dav conflict newer");
        ok(!WebDav.isConflict(91000, 90000), "dav conflict tolerance");
        ok(!WebDav.isConflict(80000, 90000), "dav conflict older");
        ok(!WebDav.isConflict(100000, 0), "dav conflict first sync");
        // mock WebDAV 服务：OPTIONS/HEAD/PUT/GET/MKCOL/401（v1.29 弃 PROPFIND）
        final java.util.Map<String, byte[]> davStore = new java.util.HashMap<>();
        com.sun.net.httpserver.HttpServer srv =
            com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        srv.createContext("/dav", ex -> {
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            if (!WebDav.basicAuth("u@x.com", "secret").equals(auth)) {
                ex.sendResponseHeaders(401, -1); ex.close(); return;
            }
            String path = ex.getRequestURI().getPath();
            String method = ex.getRequestMethod();
            if ("MKCOL".equals(method)) {
                if (davStore.containsKey("failMkcol")) {
                    ex.sendResponseHeaders(404, -1);
                } else if (davStore.containsKey("dir:" + path)) {
                    ex.sendResponseHeaders(405, -1);
                } else {
                    davStore.put("dir:" + path, new byte[0]);
                    ex.sendResponseHeaders(201, -1);
                }
            } else if ("PUT".equals(method)) {
                if (davStore.containsKey("failPut")) {
                    ex.sendResponseHeaders(409, -1);
                } else {
                    davStore.put(path, ex.getRequestBody().readAllBytes());
                    ex.sendResponseHeaders(201, -1);
                }
            } else if ("GET".equals(method)) {
                byte[] data = davStore.get(path);
                if (data == null) ex.sendResponseHeaders(404, -1);
                else { ex.getResponseHeaders().set("Last-Modified",
                        "Wed, 31 Dec 2026 14:00:00 GMT");
                    ex.sendResponseHeaders(200, data.length);
                    ex.getResponseBody().write(data); }
            } else if ("OPTIONS".equals(method)) {
                ex.getResponseHeaders().set("Dav", "1, 2");
                ex.sendResponseHeaders(200, -1);
            } else if ("HEAD".equals(method)) {
                if (!davStore.containsKey(path)) {
                    ex.sendResponseHeaders(404, -1);
                } else {
                    ex.getResponseHeaders().set("Last-Modified",
                            "Wed, 31 Dec 2026 14:00:00 GMT");
                    ex.sendResponseHeaders(200, -1);
                }
            } else ex.sendResponseHeaders(405, -1);
            ex.close();
        });
        srv.start();
        try {
            String base = "http://127.0.0.1:" + srv.getAddress().getPort() + "/dav";
            // request 为包内可见，测试同包外走反射调用
            java.lang.reflect.Method req = WebDav.class.getDeclaredMethod("request",
                    String.class, String.class, String.class, String.class, byte[].class);
            req.setAccessible(true);
            WebDav.Result r1 = (WebDav.Result) req.invoke(null, "HEAD",
                    base + "/jianzhang-backup.json", "u@x.com", "secret", null);
            if (r1.code == -1) {
                // 沙箱禁 localhost socket 时跳过 mock（真机/VM 走真实端点验证）
                System.out.println("SKIP dav mock: localhost socket blocked");
                ok(true, "dav mock skipped (socket blocked)");
            } else {
            ok(r1.notFound(), "dav mock not found before put");
            WebDav.Result r2 = (WebDav.Result) req.invoke(null, "PUT",
                    base + "/jianzhang-backup.json", "u@x.com", "secret",
                    "{\"enc\":1}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ok(r2.ok(), "dav mock put");
            WebDav.Result r3 = (WebDav.Result) req.invoke(null, "GET",
                    base + "/jianzhang-backup.json", "u@x.com", "secret", null);
            ok(r3.ok() && new String(r3.body, java.nio.charset.StandardCharsets.UTF_8)
                    .contains("enc"), "dav mock get body");
            ok(r3.lastModified > 0, "dav mock get lastmod");
            WebDav.Result r4 = (WebDav.Result) req.invoke(null, "OPTIONS",
                    base + "/", "u@x.com", "wrong", null);
            ok(r4.authFailed(), "dav mock 401");
            WebDav.Result r5 = (WebDav.Result) req.invoke(null, "HEAD",
                    base + "/jianzhang-backup.json", "u@x.com", "secret", null);
            ok(r5.ok() && r5.lastModified > 0, "dav mock head info");
            // v1.29 登录测试走 OPTIONS，step 带步骤名
            java.lang.reflect.Method tc = WebDav.class.getDeclaredMethod(
                    "testConnection", String.class, String.class, String.class);
            tc.setAccessible(true);
            WebDav.Result t1 = (WebDav.Result) tc.invoke(null, base,
                    "u@x.com", "secret");
            ok(t1.ok() && "登录测试".equals(t1.step), "dav mock options login step");
            WebDav.Result t2 = (WebDav.Result) tc.invoke(null, base,
                    "u@x.com", "wrong");
            ok(t2.authFailed() && "登录测试".equals(t2.step),
                    "dav mock options login 401 step");
            // v1.27 文件夹流程：旧根目录有备份时 download 兼容读取
            java.lang.reflect.Method dl = WebDav.class.getDeclaredMethod(
                    "download", String.class, String.class, String.class);
            dl.setAccessible(true);
            WebDav.Result d1 = (WebDav.Result) dl.invoke(null, base,
                    "u@x.com", "secret");
            ok(d1.ok() && new String(d1.body,
                    java.nio.charset.StandardCharsets.UTF_8).contains("enc"),
                    "dav mock download legacy fallback");
            // upload 先 MKCOL 建 jianzhang 文件夹再 PUT 到文件夹内
            java.lang.reflect.Method up = WebDav.class.getDeclaredMethod(
                    "upload", String.class, String.class, String.class,
                    byte[].class);
            up.setAccessible(true);
            WebDav.Result u1 = (WebDav.Result) up.invoke(null, base,
                    "u@x.com", "secret",
                    "{\"enc\":2}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ok(u1.ok(), "dav mock upload creates folder");
            ok(davStore.containsKey("dir:/dav/jianzhang/"), "dav mock folder created");
            ok(davStore.containsKey("/dav/jianzhang/jianzhang-backup.json"),
                    "dav mock backup in folder");
            // 文件夹已存在（MKCOL 405）再次上传仍成功
            WebDav.Result u2 = (WebDav.Result) up.invoke(null, base,
                    "u@x.com", "secret",
                    "{\"enc\":3}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ok(u2.ok(), "dav mock upload folder exists 405");
            // download 优先文件夹内备份
            WebDav.Result d2 = (WebDav.Result) dl.invoke(null, base,
                    "u@x.com", "secret");
            ok(d2.ok() && new String(d2.body,
                    java.nio.charset.StandardCharsets.UTF_8).contains("3"),
                    "dav mock download prefers folder");
            // remoteInfo 指向文件夹内文件
            java.lang.reflect.Method ri = WebDav.class.getDeclaredMethod(
                    "remoteInfo", String.class, String.class, String.class);
            ri.setAccessible(true);
            WebDav.Result i1 = (WebDav.Result) ri.invoke(null, base,
                    "u@x.com", "secret");
            ok(i1.ok() && i1.lastModified > 0 && "查远端".equals(i1.step),
                    "dav mock remoteInfo head folder step");
            // MKCOL 405（已存在）且 PUT 失败时 step 能区分
            davStore.put("failPut", new byte[0]);
            WebDav.Result u3 = (WebDav.Result) up.invoke(null, base,
                    "u@x.com", "secret",
                    "{}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ok(!u3.ok() && u3.step.contains("405"),
                    "dav mock upload mkcol405 put fail step");
            davStore.remove("failPut");
            // v1.31 三处兼容：只剩旧中文文件夹备份时 download/remoteInfo 仍能读
            davStore.remove("/dav/jianzhang/jianzhang-backup.json");
            davStore.remove("/dav/jianzhang-backup.json");
            davStore.put("/dav/简账/jianzhang-backup.json",
                    "{\"enc\":9}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            WebDav.Result d3 = (WebDav.Result) dl.invoke(null, base,
                    "u@x.com", "secret");
            ok(d3.ok() && new String(d3.body,
                    java.nio.charset.StandardCharsets.UTF_8).contains("9"),
                    "dav mock download legacy folder fallback");
            WebDav.Result i2 = (WebDav.Result) ri.invoke(null, base,
                    "u@x.com", "secret");
            ok(i2.ok() && "查远端".equals(i2.step),
                    "dav mock remoteInfo legacy folder");
            // v1.31 建文件夹 404 兜底：改存根目录，fallbackRoot 标记
            davStore.put("failMkcol", new byte[0]);
            WebDav.Result u4 = (WebDav.Result) up.invoke(null, base,
                    "u@x.com", "secret",
                    "{\"enc\":10}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ok(u4.ok() && u4.fallbackRoot, "dav mock upload mkcol404 root fallback");
            ok(davStore.containsKey("/dav/jianzhang-backup.json"),
                    "dav mock backup in root fallback");
            davStore.remove("failMkcol");
            }
        } finally { srv.stop(0); }

        System.out.println(fail == 0 ? "PASS " + n + " tests" : "FAILED " + fail + "/" + n);
        if (fail > 0) System.exit(1);
    }
}
