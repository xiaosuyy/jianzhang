#!/usr/bin/env python3
# 生成 assets/appicons.txt：内置离线矢量图标 + 常用应用补充瓷砖。
# 数据源：本地图标数据包（构建时处理，运行时零网络）。
# 用法：python3 tools/make_appicons.py [解包后的 package 目录，默认 /tmp/si/package]
# 输出行格式：slug \t hex \t title \t aliases(|分隔) \t path（@开头=品牌色文字瓷砖，@后为瓷砖文字）
import json
import os
import re
import sys
import unicodedata

PKG = sys.argv[1] if len(sys.argv) > 1 else "/tmp/si/package"
OUT = os.path.join(os.path.dirname(__file__), "..", "assets", "appicons.txt")

REPLACEMENTS = {
    "+": "plus", ".": "dot", "&": "and", "đ": "d", "ħ": "h", "ı": "i",
    "ĸ": "k", "ŀ": "l", "ł": "l", "ß": "ss", "ŧ": "t", "ø": "o",
}


SLUG_OVERRIDES = {
    "Amazon Identity Access Management": "amazoniam",
    "del.icio.us": "delicious",
    "F#": "fsharp",
    "Ferrari N.V.": "ferrarinv",
    "OWASP Dependency-Check": "dependencycheck",
    "Sat.1": "sat1",
    "Sphere Online Judge": "spoj",
    "Tata Consultancy Services": "tata",
    "Warner Bros.": "warnerbros",
}


def slugify(title):
    if title in SLUG_OVERRIDES:
        return SLUG_OVERRIDES[title]
    s = title.lower()
    for k, v in REPLACEMENTS.items():
        s = s.replace(k, v)
    s = unicodedata.normalize("NFD", s)
    s = "".join(c for c in s if unicodedata.category(c) != "Mn")
    return re.sub(r"[^a-z0-9]", "", s)


def round_path(path):
    # 不做坐标取整：SVG 路径里数字靠小数点/符号分隔、弧线标志位与坐标
    # 粘连（如 "0 01.07"），任何正则取整都可能把两个数并成一个或吃掉标志位。
    # 原始路径直存，APK 内 deflate 后体积可接受。
    return path


# 图标库缺失的高频应用：品牌色 + 名称文字瓷砖（非官方标志，仅个人识别）
# (slug, 中文名, 品牌色, 瓷砖文字, 别名)
SUPPLEMENTS = [
    ("cn-jd", "京东", "E1251B", "京东", "JD|京东商城|京东购物"),
    ("cn-pinduoduo", "拼多多", "E02E24", "拼多多", "PDD|拼多多购物"),
    ("cn-eleme", "饿了么", "0097FF", "饿了么", "饿了么外卖|Ele.me"),
    ("cn-amap", "高德地图", "0075FF", "高德", "高德|AMap|高德导航"),
    ("cn-didi", "滴滴出行", "FF7D41", "滴滴", "滴滴|DiDi|滴滴打车"),
    ("cn-ctrip", "携程旅行", "2577E3", "携程", "携程|Ctrip|携程旅行网"),
    ("cn-12306", "铁路12306", "2E7BD6", "12306", "12306|中国铁路|铁路12306"),
    ("cn-tmall", "天猫", "DD2727", "天猫", "天猫商城|TMall"),
    ("cn-iqiyi", "爱奇艺", "00BE06", "爱奇艺", "iQIYI|爱奇艺视频"),
    ("cn-youku", "优酷", "00A0E9", "优酷", "优酷视频|Youku"),
    ("cn-tencentvideo", "腾讯视频", "FF5C38", "腾讯视频", "腾讯视频"),
    ("cn-mgtv", "芒果TV", "FF6F00", "芒果", "芒果TV|芒果tv"),
    ("cn-huya", "虎牙直播", "FF9600", "虎牙", "虎牙|虎牙直播"),
    ("cn-douyu", "斗鱼", "FF5D23", "斗鱼", "斗鱼直播"),
    ("cn-qqmusic", "QQ音乐", "31C27C", "QQ音乐", "QQ音乐"),
    ("cn-kugou", "酷狗音乐", "2CA2F9", "酷狗", "酷狗|酷狗音乐"),
    ("cn-kuwo", "酷我音乐", "FFB400", "酷我", "酷我|酷我音乐"),
    ("cn-ximalaya", "喜马拉雅", "FC5832", "喜马拉雅", "喜马拉雅FM"),
    ("cn-dingtalk", "钉钉", "1677FF", "钉钉", "钉钉|DingTalk"),
    ("cn-feishu", "飞书", "3370FF", "飞书", "飞书|Lark"),
    ("cn-wechatwork", "企业微信", "2E7BD6", "企微", "企业微信"),
    ("cn-wps", "WPS Office", "D32F2F", "WPS", "WPS|金山文档"),
    ("cn-youdao", "有道", "D32F2F", "有道", "网易有道|有道词典|有道云笔记"),
    ("cn-icbc", "工商银行", "C7000B", "工行", "工商银行|中国工商银行|ICBC|工银"),
    ("cn-ccb", "建设银行", "0066B3", "建行", "建设银行|中国建设银行|CCB"),
    ("cn-abc", "农业银行", "009174", "农行", "农业银行|中国农业银行|ABC"),
    ("cn-boc", "中国银行", "A71E32", "中行", "中国银行|BOC|中银"),
    ("cn-cmb", "招商银行", "C7000B", "招行", "招商银行|CMB|掌上生活"),
    ("cn-psbc", "邮储银行", "007A3D", "邮储", "邮政储蓄银行|邮储银行|PSBC"),
    ("cn-spdb", "浦发银行", "003DA5", "浦发", "浦发银行|上海浦东发展银行|SPDB"),
    ("cn-cmbc", "民生银行", "005BAC", "民生", "民生银行|CMBC"),
    ("cn-citic", "中信银行", "D6000F", "中信", "中信银行|CITIC"),
    ("cn-ceb", "光大银行", "6A1B9A", "光大", "光大银行|中国光大银行|CEB"),
    ("cn-hxb", "华夏银行", "D32F2F", "华夏", "华夏银行|HXB"),
    ("cn-pinganbank", "平安银行", "F26522", "平安", "平安银行|平安口袋银行"),
    ("cn-bocm", "交通银行", "003DA5", "交行", "交通银行|BOCOM|买单吧"),
    ("cn-unionpay", "云闪付", "E60012", "云闪付", "云闪付|银联|UnionPay"),
    ("cn-chinaunicom", "中国联通", "D6000F", "联通", "中国联通|联通"),
    ("cn-chinamobile", "中国移动", "0085D0", "移动", "中国移动|移动"),
    ("cn-chinatelecom", "中国电信", "005BAC", "电信", "中国电信|电信"),
    ("cn-sfexpress", "顺丰速运", "1B1B1B", "顺丰", "顺丰|顺丰速运|SF"),
    ("cn-cainiao", "菜鸟", "0066FF", "菜鸟", "菜鸟裹裹|菜鸟驿站"),
    ("cn-yto", "圆通速递", "6A1B9A", "圆通", "圆通|圆通速递"),
    ("cn-sto", "申通快递", "FF6600", "申通", "申通|申通快递"),
    ("cn-zto", "中通快递", "003DA5", "中通", "中通|中通快递"),
    ("cn-jtexpress", "极兔速递", "D32F2F", "极兔", "极兔|极兔速递"),
    ("cn-dewu", "得物", "00C2CB", "得物", "得物App"),
    ("cn-xianyu", "闲鱼", "FFE60F", "闲鱼", "闲鱼"),
    ("cn-zhuanzhuan", "转转", "FF4D4F", "转转", "转转"),
    ("cn-beike", "贝壳找房", "00A65A", "贝壳", "贝壳|贝壳找房"),
    ("cn-lianjia", "链家", "00A65A", "链家", "链家"),
    ("cn-bosszhipin", "BOSS直聘", "00BEBD", "BOSS", "BOSS直聘|boss直聘"),
    ("cn-lagou", "拉勾招聘", "00B38A", "拉勾", "拉勾|拉勾招聘"),
    ("cn-zhaopin", "智联招聘", "2E7BD6", "智联", "智联|智联招聘"),
    ("cn-maimai", "脉脉", "1B7EF5", "脉脉", "脉脉"),
    ("cn-maoyan", "猫眼", "F03D37", "猫眼", "猫眼电影"),
    ("cn-damai", "大麦", "FF2D79", "大麦", "大麦网"),
    ("cn-fliggy", "飞猪旅行", "FFC900", "飞猪", "飞猪|飞猪旅行"),
    ("cn-qunar", "去哪儿旅行", "00AFC7", "去哪儿", "去哪儿|去哪儿旅行"),
    ("cn-tuniu", "途牛旅游", "2E9E44", "途牛", "途牛|途牛旅游"),
    ("cn-mafengwo", "马蜂窝", "FF9D00", "马蜂窝", "马蜂窝"),
    ("cn-hellobike", "哈啰", "0091FF", "哈啰", "哈啰|哈啰出行|哈罗"),
    ("cn-caocao", "曹操出行", "00A0A0", "曹操", "曹操出行"),
    ("cn-vipshop", "唯品会", "E4007F", "唯品会", "唯品会|VIP"),
    ("cn-suning", "苏宁易购", "FF6600", "苏宁", "苏宁|苏宁易购"),
    ("cn-gome", "国美", "D32F2F", "国美", "国美|真快乐"),
    ("cn-dangdang", "当当", "FF2832", "当当", "当当网"),
    ("cn-koubei", "口碑", "1677FF", "口碑", "口碑"),
    ("cn-toutiao", "今日头条", "D32F2F", "头条", "今日头条|头条"),
    ("cn-jianshu", "简书", "EA6F5A", "简书", "简书"),
    ("cn-tieba", "百度贴吧", "2932E1", "贴吧", "贴吧|百度贴吧"),
    ("cn-keep", "Keep", "584F60", "Keep", "Keep|keep"),
    ("cn-boohee", "薄荷健康", "00C2A8", "薄荷", "薄荷健康|薄荷"),
    ("cn-xueqiu", "雪球", "2E7BD6", "雪球", "雪球"),
    ("cn-eastmoney", "东方财富", "D32F2F", "东财", "东方财富|东财"),
    ("cn-tonghuashun", "同花顺", "D32F2F", "同花顺", "同花顺"),
    ("cn-futu", "富途牛牛", "FF6900", "富途", "富途|富途牛牛"),
    ("cn-tiger", "老虎证券", "FFB400", "老虎", "老虎证券|老虎国际"),
    ("cn-pingan", "平安好医生", "F26522", "平安", "平安健康|平安好医生|平安金管家"),
    ("cn-zhongan", "众安保险", "00A0A0", "众安", "众安|众安保险"),
    ("cn-picc", "中国人保", "D32F2F", "人保", "中国人保|人保"),
    ("cn-baidumap", "百度地图", "2932E1", "百度地图", "百度地图"),
    ("cn-tencentmap", "腾讯地图", "2E7BD6", "腾讯地图", "腾讯地图"),
    ("cn-qqmail", "QQ邮箱", "1EBAFC", "QQ邮箱", "QQ邮箱"),
    ("cn-163mail", "网易邮箱", "D32F2F", "163邮箱", "163邮箱|网易邮箱大师"),
    ("cn-tencentcloud", "腾讯云", "0052D9", "腾讯云", "腾讯云"),
    ("cn-huaweicloud", "华为云", "C7000B", "华为云", "华为云"),
    ("cn-microsoft", "Microsoft", "00ADEF", "微软", "微软|Microsoft"),
    ("cn-outlook", "Outlook", "0072C6", "Outlook", "Outlook|微软邮箱"),
    ("cn-onedrive", "OneDrive", "094AB2", "OneDrive", "OneDrive"),
    ("cn-teams", "Microsoft Teams", "6264A7", "Teams", "Teams|Microsoft Teams"),
    ("cn-skype", "Skype", "00AFF0", "Skype", "Skype"),
    ("cn-yahoo", "Yahoo", "6001D2", "Yahoo", "Yahoo|雅虎"),
    ("cn-chrome", "Chrome", "4285F4", "Chrome", "Chrome|谷歌浏览器"),
    ("cn-edge", "Edge", "0078D7", "Edge", "Edge|微软Edge"),
    ("cn-vscode", "VS Code", "007ACC", "VS Code", "VS Code|Visual Studio Code"),
    ("cn-shein", "SHEIN", "1B1B1B", "SHEIN", "SHEIN|希音"),
    ("cn-temu", "Temu", "FB7701", "Temu", "Temu|拼多多海外版"),
    ("cn-lazada", "Lazada", "0F146D", "Lazada", "Lazada|来赞达"),
    ("cn-booking", "Booking.com", "003580", "Booking", "Booking|缤客"),
    ("cn-genshin", "原神", "1B1B1B", "原神", "原神|Genshin"),
    ("cn-chatgpt", "ChatGPT", "10A37F", "ChatGPT", "ChatGPT|chatgpt"),
    ("cn-gemini", "Gemini", "8E75B2", "Gemini", "Gemini|谷歌Gemini"),
    ("cn-midjourney", "Midjourney", "1B1B1B", "MJ", "Midjourney|MJ"),
    ("cn-huobi", "火币", "1B5AF9", "火币", "火币|HTX"),
    ("cn-metamask", "MetaMask", "F6851B", "MetaMask", "MetaMask|小狐狸钱包"),
    ("cn-xbox", "Xbox", "107C10", "Xbox", "Xbox"),
    ("cn-hulu", "Hulu", "1CE783", "Hulu", "Hulu"),
    ("cn-disneyplus", "Disney+", "113CCF", "Disney+", "Disney+|迪士尼"),
    ("cn-capcut", "剪映", "1B1B1B", "剪映", "剪映|CapCut"),
    ("cn-deezer", "Deezer", "A238FF", "Deezer", "Deezer"),
    ("cn-weishi", "微视", "FF6F00", "微视", "微视|腾讯微视"),
    ("cn-pipixia", "皮皮虾", "FFC900", "皮皮虾", "皮皮虾"),
    ("cn-lizhi", "荔枝", "FF4D4F", "荔枝", "荔枝FM"),
    ("cn-qingting", "蜻蜓FM", "2E7BD6", "蜻蜓", "蜻蜓FM"),
    ("cn-anjuke", "安居客", "62AB00", "安居客", "安居客"),
    ("cn-guazi", "瓜子二手车", "22AC38", "瓜子", "瓜子|瓜子二手车"),
    ("cn-taopiaopiao", "淘票票", "FF2D79", "淘票票", "淘票票"),
    ("cn-jdlogistics", "京东物流", "E1251B", "京东物流", "京东物流|京东快递"),
    ("cn-wechatpay", "微信支付", "07C160", "微信支付", "微信支付"),
    ("cn-alipayhk", "AlipayHK", "1677FF", "AlipayHK", "AlipayHK|支付宝香港"),
    ("cn-baiduwaimai", "百度外卖", "2932E1", "百度外卖", "百度外卖"),
    ("cn-meituanwaimai", "美团外卖", "FFD100", "美团外卖", "美团外卖"),
    ("cn-zhixing", "智行火车票", "2E7BD6", "智行", "智行|智行火车票"),
    ("cn-huochepiao", "火车票", "2E7BD6", "火车票", "火车票"),
    ("cn-t3", "T3出行", "1B1B1B", "T3", "T3出行"),
    ("cn-paipai", "拍拍", "E1251B", "拍拍", "拍拍|拍拍二手"),
    ("cn-segmentfault", "思否", "009A61", "思否", "思否|SegmentFault"),
    ("cn-csdn", "CSDN", "FC5531", "CSDN", "CSDN|csdn"),
    ("cn-juejin", "掘金", "1E80FF", "掘金", "掘金"),
    ("cn-v2ex", "V2EX", "1B1B1B", "V2EX", "V2EX|v2ex"),
    ("cn-word", "Word", "2B579A", "Word", "Word|Microsoft Word"),
    ("cn-excel", "Excel", "217346", "Excel", "Excel|Microsoft Excel"),
    ("cn-powerpoint", "PowerPoint", "B7472A", "PPT", "PowerPoint|PPT|Microsoft PowerPoint"),
    ("cn-office", "Office", "D83B01", "Office", "Office|Microsoft Office|Office365"),
    ("cn-java", "Java", "ED8B00", "Java", "Java"),
    ("cn-weread", "微信读书", "1B88EE", "微信读书", "微信读书|WeRead"),
    ("cn-baidunetdisk", "百度网盘", "06A7FF", "百度网盘", "百度网盘|百度云"),
    ("cn-aliyundrive", "阿里云盘", "6C5CE7", "阿里云盘", "阿里云盘"),
    ("cn-quark", "夸克", "6C3CE9", "夸克", "夸克|夸克浏览器"),
    ("cn-deepseek", "DeepSeek", "4D6BFE", "DeepSeek", "DeepSeek|深度求索"),
    ("cn-doubao", "豆包", "1B1B1B", "豆包", "豆包"),
    ("cn-kimi", "Kimi", "1B1B1B", "Kimi", "Kimi|月之暗面"),
    ("cn-yuanbao", "腾讯元宝", "07C160", "元宝", "腾讯元宝|元宝"),
    ("cn-digitalrmb", "数字人民币", "C8102E", "数字人民币", "数字人民币|e-CNY"),
    ("cn-personaltax", "个人所得税", "1B6AC9", "个税", "个人所得税|个税"),
    ("cn-12123", "交管12123", "005BAC", "12123", "交管12123|12123"),
    ("cn-yibao", "国家医保服务平台", "009944", "医保", "国家医保服务平台|国家医保|医保"),
    ("cn-suishenban", "随申办", "E60012", "随申办", "随申办"),
    ("cn-yueshengshi", "粤省事", "1AAD19", "粤省事", "粤省事"),
    ("cn-zheliban", "浙里办", "E60012", "浙里办", "浙里办"),
]


def main():
    data = json.load(open(os.path.join(PKG, "_data", "simple-icons.json"),
                          encoding="utf-8"))["icons"]
    lines = []
    used = set()
    for icon in data:
        slug = slugify(icon["title"])
        if slug in used:
            # 同 slug 多品牌（如 Tata / Tata Consultancy Services）：只留第一条，
            # 否则选择器预览与保存后按 slug 取到的图标不一致
            print("WARN dup slug skipped:", icon["title"], slug)
            continue
        svg = os.path.join(PKG, "icons", slug + ".svg")
        if not os.path.isfile(svg):
            print("WARN slug mismatch:", icon["title"], slug)
            continue
        text = open(svg, encoding="utf-8").read()
        m = re.search(r'<path d="([^"]+)"', text)
        if not m:
            print("WARN no path:", slug)
            continue
        aliases = []
        a = icon.get("aliases") or {}
        aliases += a.get("aka", [])
        aliases += a.get("old", [])
        aliases += list((a.get("loc") or {}).values())
        for dup in a.get("dup", []):
            aliases.append(dup["title"])
        title = icon["title"].replace("\t", " ")
        alias_str = "|".join(x.replace("\t", " ").replace("|", "/") for x in aliases)
        lines.append("\t".join([slug, icon["hex"], title, alias_str,
                                round_path(m.group(1))]))
        used.add(slug)
    for slug, title, hexv, label, aliases in SUPPLEMENTS:
        if slug in used:
            print("WARN supplement dup:", slug)
            continue
        lines.append("\t".join([slug, hexv, title, aliases, "@" + label]))
        used.add(slug)
    lines.sort(key=lambda s: s.split("\t", 1)[0])
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("# 简账应用图标库：内置离线矢量图标 + 常用应用补充瓷砖\n")
        f.write("# slug\thex\ttitle\taliases\tpath(@开头=品牌色文字瓷砖)\n")
        f.write("\n".join(lines) + "\n")
    print("icons:", len(lines), "bytes:", os.path.getsize(OUT))


if __name__ == "__main__":
    main()
