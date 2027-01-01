package com.ro.wupinzhanghao;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Locale;
import java.util.TimeZone;

/** 六一云盘 WebDAV 客户端（纯 Java，HttpURLConnection，Basic auth）。
 *  只传现有口令加密备份的密文；凭据由调用方加密保存，本类不落盘不打日志。 */
public final class WebDav {
    public static final String BASE_URL = "https://www.now61.com/dav";
    public static final String FOLDER_NAME = "jianzhang";
    public static final String LEGACY_FOLDER_NAME = "简账";
    public static final String FILE_NAME = "jianzhang-backup.json";
    public static final int TIMEOUT_MS = 10000;

    private WebDav() {}

    public static final class Result {
        public int code;               // HTTP 状态码，网络失败为 -1
        public byte[] body;            // 响应体（GET）
        public String step = "";       // 哪一步（登录测试/建文件夹/上传/下载/查远端），报错定位用
        public long lastModified;      // 远端文件修改时间 ms，未知 0
        public String error;           // 网络异常简述（不含凭据）
        public boolean fallbackRoot;   // 上传时建文件夹失败、改存云盘根目录

        public boolean ok() { return code >= 200 && code < 300; }
        public boolean authFailed() { return code == 401 || code == 403; }
        public boolean notFound() { return code == 404; }
    }

    /** 路径段百分号编码（UTF-8，保留 unreserved 字符）。 */
    public static String encodeSegment(String s) {
        StringBuilder sb = new StringBuilder();
        for (byte b : (s == null ? "" : s).getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            boolean unreserved = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~';
            if (unreserved) sb.append((char) c);
            else sb.append('%').append(String.format(Locale.US, "%02X", c));
        }
        return sb.toString();
    }

    /** 云盘 jianzhang 文件夹 URL（带尾斜杠；中文名 MKCOL 被服务器 404，
     *  故文件夹名改 ASCII）。 */
    public static String folderUrl() { return folderUrl(BASE_URL); }

    static String folderUrl(String base) {
        return base + "/" + encodeSegment(FOLDER_NAME) + "/";
    }

    /** 备份文件 URL：jianzhang/jianzhang-backup.json。 */
    public static String fileUrl() { return fileUrl(BASE_URL); }

    static String fileUrl(String base) {
        return folderUrl(base) + FILE_NAME;
    }

    /** 根目录备份 URL（建文件夹失败时的兜底位置，也是旧版位置）。 */
    public static String legacyFileUrl() { return legacyFileUrl(BASE_URL); }

    static String legacyFileUrl(String base) {
        return base + "/" + FILE_NAME;
    }

    /** 旧中文「简账」文件夹内备份 URL（v1.27–v1.30 位置，兼容读取）。 */
    public static String legacyFolderFileUrl() {
        return legacyFolderFileUrl(BASE_URL);
    }

    static String legacyFolderFileUrl(String base) {
        return base + "/" + encodeSegment(LEGACY_FOLDER_NAME) + "/" + FILE_NAME;
    }

    /** 备份候选位置（查远端/下载依次尝试）：jianzhang 文件夹、根目录、旧中文文件夹。 */
    static String[] candidateFileUrls(String base) {
        return new String[]{fileUrl(base), legacyFileUrl(base),
                legacyFolderFileUrl(base)};
    }

    /** MKCOL 判定：201 新建成功；405 表示文件夹已存在，同样视为成功。 */
    public static boolean mkcolOk(int code) {
        return (code >= 200 && code < 300) || code == 405;
    }

    public static String basicAuth(String user, String pass) {
        String raw = (user == null ? "" : user) + ":" + (pass == null ? "" : pass);
        return "Basic " + Base64.getEncoder()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** 远端比本地上次同步新（容忍 2 秒时钟差）视为冲突，不静默覆盖。 */
    public static boolean isConflict(long remoteModified, long lastSyncAt) {
        return remoteModified > 0 && lastSyncAt > 0
                && remoteModified > lastSyncAt + 2000;
    }

    /** 解析 HTTP 日期（RFC 1123，如 Wed, 31 Dec 2026 14:00:00 GMT）。失败返回 0。 */
    public static long parseHttpDate(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        String[] patterns = {
                "EEE, dd MMM yyyy HH:mm:ss zzz",
                "EEEE, dd-MMM-yy HH:mm:ss zzz",
                "EEE MMM d HH:mm:ss yyyy"};
        for (String p : patterns) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("GMT"));
                return f.parse(s.trim()).getTime();
            } catch (Exception ignored) {}
        }
        return 0;
    }

    /** 登录/测试连接：OPTIONS 根目录。实测该服务器认证通过后拒绝
     *  PROPFIND（405），OPTIONS 假凭据 401、真凭据 2xx，故用 OPTIONS。 */
    public static Result testConnection(String user, String pass) {
        return testConnection(BASE_URL, user, pass);
    }

    static Result testConnection(String base, String user, String pass) {
        Result r = request("OPTIONS", base + "/", user, pass, null);
        r.step = "登录测试";
        return r;
    }

    /** 确保云盘 jianzhang 文件夹存在（MKCOL；已存在 405 视为成功）。 */
    public static Result ensureFolder(String user, String pass) {
        return ensureFolder(BASE_URL, user, pass);
    }

    static Result ensureFolder(String base, String user, String pass) {
        Result r = request("MKCOL", folderUrl(base), user, pass, null);
        r.step = "建文件夹";
        return r;
    }

    /** 远端备份信息：依次 HEAD jianzhang 文件夹、根目录、旧中文文件夹
     *  三处备份取 Last-Modified 头；都 404 表示云端还没有备份。 */
    public static Result remoteInfo(String user, String pass) {
        return remoteInfo(BASE_URL, user, pass);
    }

    static Result remoteInfo(String base, String user, String pass) {
        Result r = null;
        for (String url : candidateFileUrls(base)) {
            r = request("HEAD", url, user, pass, null);
            r.step = "查远端";
            if (!r.notFound()) return r;
        }
        return r;
    }

    /** 上传：先 MKCOL 建 jianzhang 文件夹，再 PUT 备份到文件夹内；
     *  建文件夹失败（非 2xx/405）不中止，改 PUT 云盘根目录兜底。 */
    public static Result upload(String user, String pass, byte[] data) {
        return upload(BASE_URL, user, pass, data);
    }

    static Result upload(String base, String user, String pass, byte[] data) {
        Result mk = ensureFolder(base, user, pass);
        if (!mkcolOk(mk.code)) {
            Result put = request("PUT", legacyFileUrl(base), user, pass, data);
            put.fallbackRoot = true;
            put.step = put.ok() ? "上传"
                    : "上传（建文件夹失败" + mk.code + "，改存根目录也失败）";
            return put;
        }
        Result put = request("PUT", fileUrl(base), user, pass, data);
        // MKCOL 405 按已存在放行，但若 PUT 也失败，要能区分是文件夹没建好
        put.step = mk.code == 405 && !put.ok()
                ? "上传（建文件夹时服务器返回405）" : "上传";
        return put;
    }

    /** 下载：依次读 jianzhang 文件夹、根目录、旧中文文件夹三处备份。 */
    public static Result download(String user, String pass) {
        return download(BASE_URL, user, pass);
    }

    static Result download(String base, String user, String pass) {
        Result r = null;
        for (String url : candidateFileUrls(base)) {
            r = request("GET", url, user, pass, null);
            r.step = "下载";
            if (!r.notFound()) return r;
        }
        return r;
    }

    static Result request(String method, String url, String user, String pass,
                          byte[] body) {
        Result r = new Result();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            try {
                conn.setRequestMethod(method);
            } catch (java.net.ProtocolException pe) {
                // 桌面 JDK 不认 MKCOL，反射设 method 字段（Android 原生支持）
                java.lang.reflect.Field f =
                        HttpURLConnection.class.getDeclaredField("method");
                f.setAccessible(true);
                f.set(conn, method);
            }
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Authorization", basicAuth(user, pass));
            conn.setRequestProperty("User-Agent", "Jianzhang-Android");
            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setFixedLengthStreamingMode(body.length);
                OutputStream out = conn.getOutputStream();
                out.write(body);
                out.close();
            }
            r.code = conn.getResponseCode();
            // 不跟随重定向：3xx 直接按错误返回。重定向会把 WebDAV 方法
            // 弄坏（实测 .cn 跳 .com 后变 405），宁可报错不静默失败。
            r.lastModified = parseHttpDate(conn.getHeaderField("Last-Modified"));
            InputStream in = r.code >= 400 ? conn.getErrorStream()
                    : conn.getInputStream();
            if (in != null) {
                r.body = readAll(in, 200L * 1024 * 1024);
                in.close();
            }
        } catch (Exception e) {
            r.code = -1;
            r.error = e.getClass().getSimpleName();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return r;
    }

    private static byte[] readAll(InputStream in, long max) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        long total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > max) throw new IllegalStateException("too large");
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }
}
