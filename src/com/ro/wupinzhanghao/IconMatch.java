package com.ro.wupinzhanghao;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
* 账号 App 图标匹配（纯逻辑，JVM 可测）。
* 图标库数据在 assets/appicons.txt（内置离线矢量图标 + 常用应用补充瓷砖），
* 本类负责：名称规范化、中文名/别名映射、精确>别名>包含的匹配与搜索排序。
*/
public final class IconMatch {

public static final class Entry {
public final String slug;
public final String hex;
public final String title;
public final String[] aliases;
public final int offset; // path 在数据文件中的字节偏移（懒解码）
public final int length; // path 字节长度

public Entry(String slug, String hex, String title, String[] aliases,
int offset, int length) {
this.slug = slug;
this.hex = hex;
this.title = title;
this.aliases = aliases;
this.offset = offset;
this.length = length;
}
}

private IconMatch() {}

/** 名称规范化：小写、去空格与常见标点、全角转半角。 */
public static String normalize(String s) {
if (s == null) return "";
StringBuilder sb = new StringBuilder(s.length());
for (int i = 0; i < s.length(); i++) {
char c = s.charAt(i);
if (c >= 'Ａ' && c <= 'Ｚ') c = (char) (c - 'Ａ' + 'A');
else if (c >= 'ａ' && c <= 'ｚ') c = (char) (c - 'ａ' + 'a');
else if (c >= '０' && c <= '９') c = (char) (c - '０' + '0');
c = Character.toLowerCase(c);
if (Character.isWhitespace(c)) continue;
if ("·・-—_./\\()（）[]《》'\"“”‘’!！?？:：;；,，".indexOf(c) >= 0) continue;
sb.append(c);
}
return sb.toString();
}

/** slug 合法性：只允许小写字母数字连字符，防毒数据注入。 */
public static String sanitizeSlug(String slug) {
if (slug == null) return "";
String s = slug.trim().toLowerCase(Locale.ROOT);
if (s.isEmpty() || s.length() > 64) return "";
for (int i = 0; i < s.length(); i++) {
char c = s.charAt(i);
if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) return "";
}
return s;
}

/**
* 中文名/常用别名 -> slug。覆盖高频中国 App 与全球常用 App 的中文叫法；
* 库里没有官方矢量的中国 App 指向 cn-* 品牌色文字瓷砖。
*/
public static final Map<String, String> ALIASES = buildAliases();

private static Map<String, String> buildAliases() {
Map<String, String> m = new LinkedHashMap<>();
// 支付/金融
put(m, "alipay", "支付宝", "支付宝钱包", "alipay");
put(m, "wechat", "微信", "wechat");
put(m, "cn-wechatpay", "微信支付");
put(m, "tencentqq", "qq", "腾讯qq", "手机qq");
put(m, "cn-unionpay", "云闪付", "银联", "unionpay");
put(m, "paypal", "paypal", "贝宝");
put(m, "applepay", "apple pay", "applepay");
put(m, "googlepay", "google pay", "googlepay", "谷歌支付");
put(m, "cn-icbc", "工商银行", "工行", "中国工商银行", "icbc", "工银");
put(m, "cn-ccb", "建设银行", "建行", "中国建设银行", "ccb");
put(m, "cn-abc", "农业银行", "农行", "中国农业银行", "abc");
put(m, "cn-boc", "中国银行", "中行", "boc", "中银");
put(m, "cn-cmb", "招商银行", "招行", "cmb", "掌上生活");
put(m, "cn-psbc", "邮储银行", "邮政储蓄银行", "psbc");
put(m, "cn-spdb", "浦发银行", "浦发", "spdb");
put(m, "cn-cmbc", "民生银行", "民生", "cmbc");
put(m, "cn-citic", "中信银行", "中信", "citic");
put(m, "cn-ceb", "光大银行", "光大", "ceb");
put(m, "cn-hxb", "华夏银行", "华夏", "hxb");
put(m, "cn-pinganbank", "平安银行", "平安口袋银行");
put(m, "cn-bocm", "交通银行", "交行", "买单吧");
put(m, "cn-xueqiu", "雪球");
put(m, "cn-eastmoney", "东方财富", "东财");
put(m, "cn-tonghuashun", "同花顺");
put(m, "cn-futu", "富途", "富途牛牛");
put(m, "cn-tiger", "老虎证券", "老虎国际");
put(m, "binance", "币安", "binance");
put(m, "okx", "okx", "欧易");
put(m, "cn-huobi", "火币", "htx");
put(m, "coinbase", "coinbase");
put(m, "cn-metamask", "metamask", "小狐狸钱包");
// 电商/本地生活
put(m, "taobao", "淘宝", "taobao", "手机淘宝");
put(m, "cn-tmall", "天猫", "tmall");
put(m, "cn-jd", "京东", "jd", "京东商城", "京东购物");
put(m, "cn-pinduoduo", "拼多多", "pdd");
put(m, "meituan", "美团", "meituan");
put(m, "cn-meituanwaimai", "美团外卖");
put(m, "cn-eleme", "饿了么", "eleme", "饿了么外卖");
put(m, "dazhongdianping", "大众点评", "点评");
put(m, "cn-koubei", "口碑");
put(m, "cn-dewu", "得物");
put(m, "cn-xianyu", "闲鱼");
put(m, "cn-zhuanzhuan", "转转");
put(m, "cn-vipshop", "唯品会", "vip");
put(m, "cn-suning", "苏宁", "苏宁易购");
put(m, "cn-gome", "国美", "真快乐");
put(m, "cn-dangdang", "当当", "当当网");
put(m, "aliexpress", "速卖通", "aliexpress");
put(m, "cn-shein", "shein", "希音");
put(m, "cn-temu", "temu");
put(m, "cn-lazada", "lazada", "来赞达");
put(m, "shopee", "shopee", "虾皮");
put(m, "amazon", "亚马逊", "amazon");
put(m, "ebay", "ebay", "易贝");
put(m, "cn-paipai", "拍拍", "拍拍二手");
// 社交/内容
put(m, "xiaohongshu", "小红书", "xiaohongshu", "rednote");
put(m, "sinaweibo", "微博", "weibo", "新浪微博");
put(m, "zhihu", "知乎", "zhihu");
put(m, "douban", "豆瓣", "douban");
put(m, "cn-tieba", "贴吧", "百度贴吧");
put(m, "cn-toutiao", "今日头条", "头条");
put(m, "cn-jianshu", "简书");
put(m, "cn-csdn", "csdn");
put(m, "cn-juejin", "掘金");
put(m, "cn-v2ex", "v2ex");
put(m, "cn-segmentfault", "思否", "segmentfault");
put(m, "tiktok", "抖音", "douyin", "tiktok");
put(m, "kuaishou", "快手", "kuaishou");
put(m, "bilibili", "哔哩哔哩", "b站", "bilibili", "哔哩");
put(m, "cn-weishi", "微视", "腾讯微视");
put(m, "cn-pipixia", "皮皮虾");
put(m, "youtube", "youtube", "油管", "优兔");
put(m, "instagram", "instagram", "ins", "照片墙");
put(m, "facebook", "facebook", "脸书", "fb");
put(m, "x", "x", "推特", "twitter");
put(m, "telegram", "telegram", "电报", "纸飞机");
put(m, "whatsapp", "whatsapp");
put(m, "discord", "discord");
put(m, "reddit", "reddit", "红迪");
put(m, "pinterest", "pinterest");
put(m, "snapchat", "snapchat", "色拉布");
put(m, "threads", "threads");
put(m, "line", "line", "连我");
put(m, "kakaotalk", "kakaotalk", "kakao");
put(m, "signal", "signal");
put(m, "twitch", "twitch");
// 视频/音乐/音频
put(m, "cn-iqiyi", "爱奇艺", "iqiyi");
put(m, "cn-youku", "优酷", "youku");
put(m, "cn-tencentvideo", "腾讯视频");
put(m, "cn-mgtv", "芒果tv", "芒果");
put(m, "cn-huya", "虎牙", "虎牙直播");
put(m, "cn-douyu", "斗鱼", "斗鱼直播");
put(m, "neteasecloudmusic", "网易云音乐", "网易云");
put(m, "cn-qqmusic", "qq音乐");
put(m, "cn-kugou", "酷狗", "酷狗音乐");
put(m, "cn-kuwo", "酷我", "酷我音乐");
put(m, "spotify", "spotify", "声田");
put(m, "applemusic", "apple music", "苹果音乐");
put(m, "cn-ximalaya", "喜马拉雅", "喜马拉雅fm");
put(m, "cn-lizhi", "荔枝", "荔枝fm");
put(m, "cn-qingting", "蜻蜓fm", "蜻蜓");
put(m, "netflix", "netflix", "奈飞");
put(m, "cn-hulu", "hulu");
put(m, "cn-disneyplus", "disney+", "迪士尼");
// 出行/旅行
put(m, "cn-amap", "高德地图", "高德", "amap");
put(m, "cn-baidumap", "百度地图");
put(m, "cn-tencentmap", "腾讯地图");
put(m, "baidu", "百度", "baidu");
put(m, "cn-didi", "滴滴", "滴滴出行", "didi", "滴滴打车");
put(m, "cn-caocao", "曹操出行");
put(m, "cn-t3", "t3出行");
put(m, "cn-hellobike", "哈啰", "哈啰出行", "哈罗");
put(m, "cn-ctrip", "携程", "携程旅行", "ctrip");
put(m, "cn-fliggy", "飞猪", "飞猪旅行");
put(m, "cn-qunar", "去哪儿", "去哪儿旅行");
put(m, "cn-tuniu", "途牛", "途牛旅游");
put(m, "cn-mafengwo", "马蜂窝");
put(m, "cn-12306", "12306", "铁路12306", "中国铁路");
put(m, "cn-zhixing", "智行", "智行火车票");
put(m, "cn-booking", "booking", "缤客", "booking.com");
put(m, "airbnb", "airbnb", "爱彼迎");
put(m, "uber", "uber", "优步");
put(m, "grab", "grab");
put(m, "airchina", "中国国航", "国航");
put(m, "chinaeasternairlines", "东方航空", "东航");
put(m, "chinasouthernairlines", "南方航空", "南航");
// 快递
put(m, "cn-sfexpress", "顺丰", "顺丰速运", "sf");
put(m, "cn-cainiao", "菜鸟", "菜鸟裹裹", "菜鸟驿站");
put(m, "cn-yto", "圆通", "圆通速递");
put(m, "cn-sto", "申通", "申通快递");
put(m, "cn-zto", "中通", "中通快递");
put(m, "cn-jtexpress", "极兔", "极兔速递");
put(m, "cn-jdlogistics", "京东物流", "京东快递");
// 办公/工具/云
put(m, "cn-dingtalk", "钉钉", "dingtalk");
put(m, "cn-feishu", "飞书", "lark");
put(m, "cn-wechatwork", "企业微信", "企微");
put(m, "cn-wps", "wps", "金山文档");
put(m, "cn-youdao", "有道", "网易有道", "有道词典", "有道云笔记");
put(m, "notion", "notion");
put(m, "evernote", "印象笔记", "evernote");
put(m, "cn-qqmail", "qq邮箱");
put(m, "cn-163mail", "163邮箱", "网易邮箱");
put(m, "gmail", "gmail", "谷歌邮箱");
put(m, "cn-outlook", "outlook", "微软邮箱");
put(m, "cn-onedrive", "onedrive");
put(m, "cn-teams", "teams", "microsoft teams");
put(m, "cn-skype", "skype");
put(m, "zoom", "zoom");
put(m, "slack", "slack");
put(m, "dropbox", "dropbox");
put(m, "icloud", "icloud");
put(m, "alibabacloud", "阿里云");
put(m, "cn-tencentcloud", "腾讯云");
put(m, "cn-huaweicloud", "华为云");
put(m, "amazonwebservices", "aws", "亚马逊云");
put(m, "googlecloud", "google cloud", "谷歌云");
put(m, "cn-capcut", "剪映", "capcut");
put(m, "adobephotoshop", "photoshop", "ps");
put(m, "adobeillustrator", "illustrator");
put(m, "adobepremierepro", "premiere", "pr");
put(m, "figma", "figma");
put(m, "canva", "canva", "可画");
put(m, "github", "github");
put(m, "gitlab", "gitlab");
put(m, "cn-vscode", "vs code", "vscode", "visual studio code");
put(m, "cn-chrome", "chrome", "谷歌浏览器");
put(m, "cn-edge", "edge", "微软edge");
put(m, "firefox", "firefox", "火狐");
// 运营商/品牌/系统
put(m, "cn-chinaunicom", "中国联通", "联通");
put(m, "cn-chinamobile", "中国移动", "移动");
put(m, "cn-chinatelecom", "中国电信", "电信");
put(m, "huawei", "华为", "huawei");
put(m, "xiaomi", "小米", "xiaomi");
put(m, "oppo", "oppo");
put(m, "vivo", "vivo");
put(m, "honor", "荣耀", "honor");
put(m, "samsung", "三星", "samsung");
put(m, "apple", "苹果", "apple");
put(m, "google", "谷歌", "google");
put(m, "cn-microsoft", "微软", "microsoft");
put(m, "lenovo", "联想", "lenovo");
put(m, "harmonyos", "鸿蒙", "harmonyos");
put(m, "appgallery", "应用市场", "华为应用市场");
// 游戏/AI/其他
put(m, "steam", "steam");
put(m, "epicgames", "epic", "epic games");
put(m, "playstation", "playstation", "psn");
put(m, "cn-xbox", "xbox");
put(m, "nintendoswitch", "switch", "任天堂");
put(m, "cn-genshin", "原神", "genshin");
put(m, "cn-chatgpt", "chatgpt");
put(m, "openai", "openai");
put(m, "anthropic", "claude", "anthropic");
put(m, "cn-gemini", "gemini");
put(m, "cn-midjourney", "midjourney", "mj");
put(m, "cn-keep", "keep");
put(m, "cn-boohee", "薄荷健康", "薄荷");
put(m, "duolingo", "多邻国", "duolingo");
put(m, "cn-bosszhipin", "boss直聘");
put(m, "cn-lagou", "拉勾", "拉勾招聘");
put(m, "cn-zhaopin", "智联招聘", "智联");
put(m, "cn-maimai", "脉脉");
put(m, "cn-beike", "贝壳", "贝壳找房");
put(m, "cn-lianjia", "链家");
put(m, "cn-anjuke", "安居客");
put(m, "cn-guazi", "瓜子", "瓜子二手车");
put(m, "cn-maoyan", "猫眼", "猫眼电影");
put(m, "cn-damai", "大麦", "大麦网");
put(m, "cn-taopiaopiao", "淘票票");
put(m, "cn-pingan", "平安好医生", "平安健康", "平安金管家");
put(m, "cn-zhongan", "众安", "众安保险");
put(m, "cn-picc", "中国人保", "人保");
// 办公/AI/政务等补充瓷砖
put(m, "cn-word", "word", "microsoftword");
put(m, "cn-excel", "excel", "microsoftexcel");
put(m, "cn-powerpoint", "powerpoint", "ppt", "microsoftpowerpoint");
put(m, "cn-office", "office", "microsoftoffice", "office365");
put(m, "cn-java", "java");
put(m, "cn-weread", "微信读书", "weread");
put(m, "cn-baidunetdisk", "百度网盘", "百度云");
put(m, "cn-aliyundrive", "阿里云盘");
put(m, "cn-quark", "夸克", "夸克浏览器");
put(m, "cn-deepseek", "deepseek", "深度求索");
put(m, "cn-doubao", "豆包");
put(m, "cn-kimi", "kimi", "月之暗面");
put(m, "cn-yuanbao", "腾讯元宝", "元宝");
put(m, "cn-digitalrmb", "数字人民币");
put(m, "cn-personaltax", "个人所得税", "个税");
put(m, "cn-12123", "交管12123", "12123");
put(m, "cn-yibao", "国家医保服务平台", "国家医保", "医保");
put(m, "cn-suishenban", "随申办");
put(m, "cn-yueshengshi", "粤省事");
put(m, "cn-zheliban", "浙里办");
return m;
}

/** 图标选择器默认展示的常用 App（slug 必须存在于图标库，测试校验）。 */
public static final String[] HOT_SLUGS = {"alipay", "wechat", "tencentqq", "taobao",
"cn-jd", "cn-pinduoduo", "meituan", "cn-eleme", "tiktok", "kuaishou",
"bilibili", "xiaohongshu", "sinaweibo", "zhihu", "neteasecloudmusic",
"cn-qqmusic", "baidu", "cn-amap", "cn-didi", "cn-ctrip", "cn-12306",
"cn-icbc", "cn-ccb", "cn-cmb", "cn-unionpay", "github", "google", "apple",
"cn-microsoft", "cn-chatgpt", "cn-deepseek", "steam", "netflix", "spotify",
"youtube", "instagram", "telegram", "whatsapp", "discord", "amazon",
"paypal", "cn-dingtalk", "cn-feishu", "notion", "cn-iqiyi", "cn-youku",
"cn-tencentvideo", "cn-huya", "cn-dewu", "cn-xianyu", "cn-sfexpress",
"cn-cainiao", "huawei", "xiaomi", "cn-chrome", "cn-vscode", "cn-wps",
"cn-keep", "cn-xueqiu", "binance", "okx"};

private static void put(Map<String, String> m, String slug, String... names) {
for (String n: names) m.put(normalize(n), slug);
}

/**
* 按 App 名称匹配图标 slug：别名精确 > 标题/slug 精确 > 包含。
* 匹配不到返回 null（回退首字母瓷砖）。entries 为图标库全部条目。
*/
public static String match(String appName, List<Entry> entries,
Map<String, Entry> bySlug) {
String q = normalize(appName);
if (q.isEmpty()) return null;
String alias = ALIASES.get(q);
if (alias!= null && bySlug.containsKey(alias)) return alias;
Entry exact = bySlug.get(q);
if (exact!= null) return exact.slug;
for (Entry e: entries) {
if (normalize(e.title).equals(q)) return e.slug;
for (String a: e.aliases) {
if (normalize(a).equals(q)) return e.slug;
}
}
// 包含匹配：名称包含品牌名或品牌名包含名称，取最长品牌名避免误配
String best = null;
int bestLen = 0;
for (Map.Entry<String, String> en: ALIASES.entrySet()) {
String key = en.getKey();
if (key.length() >= 2 && (q.contains(key) || (q.length() >= 3 && key.contains(q)))
&& key.length() > bestLen && bySlug.containsKey(en.getValue())) {
best = en.getValue();
bestLen = key.length();
}
}
if (best!= null) return best;
for (Entry e: entries) {
String t = normalize(e.title);
if (t.length() >= 3 && (q.contains(t) || (q.length() >= 3 && t.contains(q)))
&& t.length() > bestLen) {
best = e.slug;
bestLen = t.length();
}
}
return best;
}

/** 图标库搜索：中文别名/英文标题/slug 均可，精确与前缀优先，最多 limit 条。 */
public static List<Entry> search(String query, List<Entry> entries,
Map<String, Entry> bySlug, int limit) {
String q = normalize(query);
List<Entry> out = new ArrayList<>();
if (q.isEmpty()) return out;
java.util.Set<String> seen = new java.util.HashSet<>();
String alias = ALIASES.get(q);
if (alias!= null && bySlug.containsKey(alias)) {
out.add(bySlug.get(alias));
seen.add(alias);
}
// 标题/slug 前缀（先于别名包含，避免搜单字母时被别名填满）
for (Entry e: entries) {
if (out.size() >= limit) return out;
if (seen.contains(e.slug)) continue;
if (normalize(e.title).startsWith(q) || e.slug.startsWith(q)) {
out.add(e);
seen.add(e.slug);
}
}
// 别名包含
for (Map.Entry<String, String> en: ALIASES.entrySet()) {
if (out.size() >= limit) return out;
if (en.getKey().contains(q) &&!seen.contains(en.getValue())
&& bySlug.containsKey(en.getValue())) {
out.add(bySlug.get(en.getValue()));
seen.add(en.getValue());
}
}
// 标题/slug/别名包含
for (Entry e: entries) {
if (out.size() >= limit) return out;
if (seen.contains(e.slug)) continue;
boolean hit = normalize(e.title).contains(q) || e.slug.contains(q);
if (!hit) {
for (String a: e.aliases) {
if (normalize(a).contains(q)) { hit = true; break;}
}
}
if (hit) {
out.add(e);
seen.add(e.slug);
}
}
return out;
}

/** 解析数据文件一行（不含 path 内容时 offset/length 由调用方填）。 */
public static String[] splitLine(String line) {
return line.split("\t", -1);
}

public static Map<String, Entry> indexBySlug(List<Entry> entries) {
Map<String, Entry> m = new HashMap<>();
for (Entry e: entries) m.put(e.slug, e);
return m;
}
}
