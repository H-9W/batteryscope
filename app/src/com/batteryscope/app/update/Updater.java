package com.batteryscope.app.update;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import com.batteryscope.app.Version;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 应用内在线更新（1.3.1）。
 *
 * <p>流程：读 GitHub 最新 Release → 与本机 versionName 比较 → 有新版本就弹应用内的更新页 →
 * 用户在页面上点「立即更新」→ 应用自己下载 APK（带进度、可取消）→ 交给系统安装器安装。
 * 全程不跳浏览器，也不需要用户自己去 Releases 页面找安装包。</p>
 *
 * <p>安全上做了三道闸：①下载完比对字节数；②用 {@link PackageManager#getPackageArchiveInfo}
 * 读下载到的 APK，包名必须一致、versionName 必须等于 Release 的 tag；③安装前检查
 * 「安装未知应用」权限。只有三条都过才拉起安装器。</p>
 */
public final class Updater {

    public static final String REPO = "H-9W/batteryscope";
    /** GitHub 的「最新正式版」接口：草稿与 prerelease 不会被返回 */
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    public static final String APK_MIME = "application/vnd.android.package-archive";
    /** 下载固定落到这个文件名，{@link ApkProvider} 按同名读取，避免路径注入 */
    public static final String APK_FILE = "update.apk";

    private Updater() {
    }

    public interface Progress {
        void onProgress(int pct, long done, long total);
    }

    /** 一次检查的结果 */
    public static final class Info {
        public String tag = "";
        public String title = "";
        public String notes = "";
        public String apkName = "";
        public String apkUrl = "";
        public long size;
        public int[] ver = new int[]{0};
        /** 本机是否比这个版本旧 */
        public boolean newer;

        public String versionName() {
            return ver.length == 1 ? String.valueOf(ver[0]) : join(ver);
        }

        public String sizeText() {
            if (size <= 0) return "未知";
            if (size < 1024 * 1024) return String.format(java.util.Locale.US, "%.0f KB", size / 1024.0);
            return String.format(java.util.Locale.US, "%.1f MB", size / (1024.0 * 1024.0));
        }
    }

    // ------------------------------------------------------------ 检查

    /**
     * 拉取最新 Release 并与本机版本比较。
     *
     * @throws IOException 网络不可用 / 接口异常 / 仓库没有正式 Release
     */
    public static Info latest() throws IOException {
        String json = get(API);
        Info info = new Info();
        info.tag = str(json, "tag_name");
        info.title = str(json, "name");
        info.notes = str(json, "body");
        info.ver = versionOf(info.tag.length() > 0 ? info.tag : info.title);
        if (info.tag.length() == 0) info.tag = "v" + join(info.ver);

        // 资产：优先名字像 BatteryScope 的那个 .apk
        String[] asset = pickApk(json);
        info.apkName = asset[0];
        info.apkUrl = asset[1];
        info.size = parseLong(asset[2]);
        if (info.apkUrl.length() == 0) {
            throw new IOException("这个 Release 没有附带安装包");
        }
        info.newer = compare(info.ver, versionOf(Version.NAME)) > 0;
        return info;
    }

    /** a 比 b 新的返回正数；只比数字段，"1.3" 与 "1.3.0" 视为相同 */
    public static int compare(int[] a, int[] b) {
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) return x > y ? 1 : -1;
        }
        return 0;
    }

    /** "v1.3.1" / "1.3.1" / "1.3.1-beta" → {1,3,1} */
    public static int[] versionOf(String s) {
        if (s == null) return new int[]{0};
        StringBuilder num = new StringBuilder();
        int start = -1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                if (start < 0) start = i;
                num.append(c);
            } else if (c == '.') {
                if (start >= 0) num.append('.');
            } else if (start >= 0) {
                break;
            }
        }
        String[] parts = num.toString().split("\\.");
        int n = 0;
        for (String p : parts) if (p.length() > 0) n++;
        if (n == 0) return new int[]{0};
        int[] v = new int[n];
        int k = 0;
        for (String p : parts) {
            if (p.length() == 0) continue;
            try {
                v[k++] = Integer.parseInt(p);
            } catch (NumberFormatException e) {
                v[k++] = 0;
            }
        }
        return v;
    }

    private static String join(int[] v) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length; i++) {
            if (i > 0) b.append('.');
            b.append(v[i]);
        }
        return b.toString();
    }

    // ------------------------------------------------------------ 下载

    /**
     * 下载安装包到缓存目录（固定文件名 update.apk）。
     *
     * @return 下载好的文件
     * @throws IOException 网络错误、写盘失败、字节数对不上、或下载到的不是这个应用的包
     */
    public static File download(Context c, Info info, Progress p) throws IOException {
        File dir = c.getCacheDir();
        File out = new File(dir, APK_FILE);
        if (out.exists() && !out.delete()) {
            throw new IOException("旧的安装包删不掉");
        }
        HttpURLConnection conn = open(info.apkUrl);
        try {
            long total = conn.getContentLengthLong();
            if (total <= 0) total = info.size;
            InputStream in = conn.getInputStream();
            FileOutputStream fos = new FileOutputStream(out);
            byte[] buf = new byte[32 * 1024];
            long done = 0;
            int lastPct = -1;
            try {
                int n;
                while ((n = in.read(buf)) > 0) {
                    fos.write(buf, 0, n);
                    done += n;
                    if (total > 0) {
                        int pct = (int) Math.min(100, done * 100 / total);
                        if (pct != lastPct && (pct % 2 == 0 || pct >= 99)) {
                            lastPct = pct;
                            if (p != null) p.onProgress(pct, done, total);
                        }
                    }
                }
                fos.flush();
            } finally {
                try {
                    fos.close();
                } catch (IOException ignored) {
                }
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        } finally {
            conn.disconnect();
        }

        long got = out.length();
        if (info.size > 0 && got != info.size) {
            out.delete();
            throw new IOException("下载不完整：" + got + " / " + info.size + " 字节");
        }
        if (got < 50_000) {
            out.delete();
            throw new IOException("下载到的文件太小，不像安装包");
        }
        verifyPackage(c, out, info);
        if (p != null) p.onProgress(100, got, got);
        return out;
    }

    /** 包名与版本必须对得上，防止仓库放错资产或下到一半的中间产物 */
    private static void verifyPackage(Context c, File apk, Info info) throws IOException {
        PackageManager pm = c.getPackageManager();
        PackageInfo pi = pm.getPackageArchiveInfo(apk.getPath(), 0);
        if (pi == null) {
            apk.delete();
            throw new IOException("下载到的文件不是有效的安装包");
        }
        if (!c.getPackageName().equals(pi.packageName)) {
            apk.delete();
            throw new IOException("安装包包名不符：" + pi.packageName);
        }
        if (info.ver.length > 0 && compare(versionOf(pi.versionName), info.ver) != 0) {
            apk.delete();
            throw new IOException("安装包版本不符：" + pi.versionName + " ≠ " + info.versionName());
        }
        // 1.3.4：签名必须和本机装的那份一致，否则系统一定拒绝覆盖安装。
        // 真机上就踩到过：旧版是用另一把密钥签的，下载完整、版本也对，
        // 点了「安装」系统才报 INSTALL_FAILED_UPDATE_INCOMPATIBLE，白白高兴一场。
        if (!signatureMatches(c, apk.getPath())) {
            apk.delete();
            throw new IOException("这个安装包的签名和本机不一致，系统不会允许覆盖安装。"
                    + "旧版可能是用另一把密钥签的，只能先卸载旧版再装新版（卸载会清掉历史记录）。");
        }
    }

    /**
     * 下载到的 APK 与本机已装应用的签名是否一致。
     *
     * <p>任意一方读不到签名（极老的 ROM / 没给权限）时返回 true ——
     * 这里只拦「明确不一致」的情况，不在信息不足时误伤正常更新。</p>
     */
    private static boolean signatureMatches(Context c, String apkPath) {
        try {
            PackageManager pm = c.getPackageManager();
            int flag = Build.VERSION.SDK_INT >= 28
                    ? PackageManager.GET_SIGNING_CERTIFICATES
                    : PackageManager.GET_SIGNATURES;
            android.content.pm.Signature[] mine = signaturesOf(pm.getPackageInfo(c.getPackageName(), flag));
            android.content.pm.Signature[] theirs = signaturesOf(pm.getPackageArchiveInfo(apkPath, flag));
            if (mine == null || theirs == null || mine.length == 0 || theirs.length == 0) return true;
            for (android.content.pm.Signature a : mine) {
                boolean hit = false;
                for (android.content.pm.Signature b : theirs) {
                    if (a.equals(b)) {
                        hit = true;
                        break;
                    }
                }
                if (!hit) return false;
            }
            return true;
        } catch (Throwable t) {
            return true;
        }
    }

    private static android.content.pm.Signature[] signaturesOf(PackageInfo pi) {
        if (pi == null) return null;
        if (Build.VERSION.SDK_INT >= 28) {
            if (pi.signingInfo == null) return null;
            return pi.signingInfo.hasMultipleSigners()
                    ? pi.signingInfo.getApkContentsSigners()
                    : pi.signingInfo.getSigningCertificateHistory();
        }
        return pi.signatures;
    }

    // ------------------------------------------------------------ 安装

    /** 系统设置里是否已允许本应用安装 APK（Android 8 起是「按应用」授权） */
    public static boolean canInstall(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            return c.getPackageManager().canRequestPackageInstalls();
        }
        return true;
    }

    /** 跳到「安装未知应用」授权页；用户回来后再点一次更新即可 */
    public static void openInstallSettings(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + c.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
                return;
            } catch (Exception ignored) {
            }
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }
        try {
            Intent i = new Intent(Settings.ACTION_SECURITY_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    /**
     * 拉起系统安装器。安装界面由系统弹（这是 Android 的硬规定，应用不能静默自装），
     * 但安装包已经躺在本地、来源就是应用自己，不需要浏览器、不需要用户去仓库里翻。
     */
    public static void install(Context c, File apk) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(ApkProvider.uri(), APK_MIME);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    /** 下载好但还没装的包，退出应用后也还在，下次点「立即更新」可直接复用 */
    public static File cachedApk(Context c) {
        File f = new File(c.getCacheDir(), APK_FILE);
        return f.exists() && f.length() > 50_000 ? f : null;
    }

    /**
     * 上一次下好的包，而且确实是这次要装的版本（1.3.2）。
     *
     * <p>用户下载完、系统安装界面被关掉（或他先点了「以后再说」），包还在缓存里。
     * 再次打开更新页时不必重下，这里顺手做一遍包名 / 版本校验，通过就直接给「立即安装」。</p>
     */
    public static File cachedFor(Context c, Info info) {
        File f = cachedApk(c);
        if (f == null) return null;
        try {
            PackageManager pm = c.getPackageManager();
            PackageInfo pi = pm.getPackageArchiveInfo(f.getPath(), 0);
            if (pi == null) return null;
            if (!c.getPackageName().equals(pi.packageName)) return null;
            if (info.ver.length > 0 && compare(versionOf(pi.versionName), info.ver) != 0) return null;
            if (info.size > 0 && f.length() != info.size) return null;
            // 1.3.4：签名不一致的包就别摆「立即安装」了，点了只会被系统拒
            if (!signatureMatches(c, f.getPath())) return null;
            return f;
        } catch (Throwable t) {
            return null;
        }
    }

    public static void clearCache(Context c) {
        File f = new File(c.getCacheDir(), APK_FILE);
        if (f.exists()) f.delete();
    }

    // ------------------------------------------------------------ HTTP / JSON

    private static String get(String url) throws IOException {
        HttpURLConnection conn = open(url);
        try {
            int code = conn.getResponseCode();
            if (code != 200) {
                throw new IOException("GitHub 接口返回 " + code);
            }
            InputStream in = conn.getInputStream();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream(16 * 1024);
            byte[] buf = new byte[8 * 1024];
            try {
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            } finally {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(15000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "BatteryScope/" + Version.NAME);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        return conn;
    }

    /** 读一个顶层字符串字段（够用即可，不引入 JSON 库） */
    private static String str(String json, String key) {
        if (json == null) return "";
        int k = json.indexOf("\"" + key + "\"");
        if (k < 0) return "";
        int colon = json.indexOf(':', k + key.length() + 2);
        if (colon < 0) return "";
        int q = json.indexOf('"', colon);
        if (q < 0) return "";
        StringBuilder b = new StringBuilder();
        for (int i = q + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\') {
                if (i + 1 >= json.length()) break;
                char e = json.charAt(i + 1);
                if (e == 'n') b.append('\n');
                else if (e == 't') b.append('\t');
                else if (e == 'r') b.append('\r');
                else if (e == 'u') {
                    if (i + 5 < json.length()) {
                        try {
                            b.append((char) Integer.parseInt(json.substring(i + 2, i + 6), 16));
                        } catch (NumberFormatException ignored) {
                        }
                        i += 4;
                    }
                } else b.append(e);
                i++;
            } else if (c == '"') {
                break;
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    /**
     * 在 assets 数组里挑一个安装包。
     *
     * @return {文件名, 下载地址, 字节数}
     */
    private static String[] pickApk(String json) {
        String fallbackName = "", fallbackUrl = "", fallbackSize = "";
        int as = json.indexOf("\"assets\"");
        if (as < 0) return new String[]{"", "", ""};
        int lb = json.indexOf('[', as);
        if (lb < 0) return new String[]{"", "", ""};
        int depth = 0;
        boolean inStr = false;
        int end = -1;
        for (int i = lb; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inStr) {
                if (c == '\\') i++;
                else if (c == '"') inStr = false;
            } else if (c == '"') inStr = true;
            else if (c == '[') depth++;
            else if (c == ']') {
                depth--;
                if (depth == 0) {
                    end = i;
                    break;
                }
            }
        }
        if (end < 0) end = json.length();
        String block = json.substring(lb, end + 1);

        int from = 0;
        while (true) {
            int u = block.indexOf("\"browser_download_url\"", from);
            if (u < 0) break;
            int colon = block.indexOf(':', u);
            int q1 = block.indexOf('"', colon);
            int q2 = block.indexOf('"', q1 + 1);
            if (q1 < 0 || q2 < 0) break;
            String url = block.substring(q1 + 1, q2);
            // 同一个对象的 name / size 在这个 url 之前（GitHub 资产对象的字段顺序：
            // url, id, node_id, name, label, uploader{...}, content_type, state, size, ..., browser_download_url）。
            // 注意不能靠 lastIndexOf('{') 找对象起点 —— 资产里还嵌着 uploader 对象，
            // 那个 '{' 在 name 之后，会把 name 整段跳过（1.3.1 联调时真踩过）。
            // 这里直接在本对象的扫描区间 [from, u) 内取最后一次出现的 name / size。
            String name = "", size = "";
            int nk = block.lastIndexOf("\"name\"", u);
            if (nk >= from) {
                int c2 = block.indexOf(':', nk);
                int a1 = block.indexOf('"', c2);
                int a2 = block.indexOf('"', a1 + 1);
                if (a1 >= 0 && a2 > a1) name = block.substring(a1 + 1, a2);
            }
            int sk = block.lastIndexOf("\"size\"", u);
            if (sk >= from) {
                int c3 = block.indexOf(':', sk);
                int a3 = c3;
                while (a3 < u && !Character.isDigit(block.charAt(a3))) a3++;
                int a4 = a3;
                while (a4 < u && Character.isDigit(block.charAt(a4))) a4++;
                if (a4 > a3) size = block.substring(a3, a4);
            }
            if (name.length() > 0 && name.toLowerCase(java.util.Locale.US).endsWith(".apk")) {
                if (name.toLowerCase(java.util.Locale.US).contains("batteryscope")) {
                    return new String[]{name, url, size};
                }
                if (fallbackUrl.length() == 0) {
                    fallbackName = name;
                    fallbackUrl = url;
                    fallbackSize = size;
                }
            }
            from = q2 + 1;
        }
        return new String[]{fallbackName, fallbackUrl, fallbackSize};
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (Exception e) {
            return 0L;
        }
    }
}
