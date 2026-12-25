package com.lean.board.engine;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 把打包在 assets/engines/ 下的大体积权重（NNUE 网络、KataGo 模型、Rapfi 权重等）
 * 在首次使用时复制到应用私有目录（files/engines/...）。
 * 安装包内放 assets 是因为 APK 里不能直接执行权重文件，且 assets 支持压缩减小安装包。
 */
final class EngineAssets {

    /** 权重资源版本；升级内置权重时改这个数字即可触发重新复制。 */
    private static final String ASSET_VERSION = "1";

    private EngineAssets() {
    }

    static synchronized File ensure(Context ctx, String name) throws IOException {
        File base = new File(ctx.getFilesDir(), "engines");
        File dir = new File(base, name);
        File marker = new File(dir, ".assets_version");
        if (marker.isFile() && ASSET_VERSION.equals(readSmall(marker))) return dir;
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("mkdirs failed: " + dir);
        copyDir(ctx.getAssets(), "engines/" + name, dir);
        writeSmall(marker, ASSET_VERSION);
        return dir;
    }

    private static void copyDir(AssetManager am, String path, File dst) throws IOException {
        String[] children = am.list(path);
        if (children == null || children.length == 0) {
            copyFile(am, path, dst);
            return;
        }
        if (!dst.exists() && !dst.mkdirs()) throw new IOException("mkdirs failed: " + dst);
        for (String child : children) copyDir(am, path + "/" + child, new File(dst, child));
    }

    private static void copyFile(AssetManager am, String path, File dst) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        File tmp = new File(dst.getAbsolutePath() + ".tmp");
        try (InputStream in = am.open(path); OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (dst.exists() && !dst.delete()) {
            // 允许覆盖失败时继续，后面 rename 会失败并抛出
        }
        if (!tmp.renameTo(dst)) {
            tmp.delete();
            throw new IOException("rename failed: " + dst);
        }
    }

    private static String readSmall(File f) {
        try (InputStream in = new java.io.FileInputStream(f)) {
            byte[] b = new byte[32];
            int n = in.read(b);
            return n <= 0 ? "" : new String(b, 0, n, "UTF-8").trim();
        } catch (IOException e) {
            return "";
        }
    }

    private static void writeSmall(File f, String s) throws IOException {
        try (OutputStream out = new FileOutputStream(f)) {
            out.write(s.getBytes("UTF-8"));
        }
    }
}