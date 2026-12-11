import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * 把 aapt2 产出的 base.apk + classes.dex 重新打成 APK。
 *
 * 关键点：所有条目都用 STORED（不压缩）。aapt2 默认就是这么干的，
 * 而 .NET / JAR 签名器重写 zip 时会把条目 deflate 掉——AndroidManifest.xml
 * 与 resources.arsc 被压缩后，部分 ROM 上会解析失败或启动即崩。
 */
public final class PackApk {

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("usage: PackApk <base.apk> <classes.dex> <out.apk>");
            System.exit(2);
        }
        File base = new File(args[0]);
        File dex = new File(args[1]);
        File out = new File(args[2]);
        if (out.exists() && !out.delete()) throw new IOException("can not delete " + out);

        ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out), 1 << 16));
        try {
            ZipFile zin = new ZipFile(base);
            try {
                Enumeration<? extends ZipEntry> en = zin.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    if ("classes.dex".equals(e.getName())) continue;
                    byte[] data = readAll(zin.getInputStream(e));
                    put(zos, e.getName(), data, e.getTime());
                }
            } finally {
                zin.close();
            }
            put(zos, "classes.dex", readAll(new FileInputStream(dex)), System.currentTimeMillis());
        } finally {
            zos.close();
        }
        System.out.println("packed " + out + " (" + out.length() + " bytes)");
    }

    private static void put(ZipOutputStream zos, String name, byte[] data, long time) throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setMethod(ZipEntry.STORED);
        e.setSize(data.length);
        e.setCompressedSize(data.length);
        CRC32 crc = new CRC32();
        crc.update(data);
        e.setCrc(crc.getValue());
        e.setTime(time);
        zos.putNextEntry(e);
        zos.write(data);
        zos.closeEntry();
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        } finally {
            in.close();
        }
    }

    private PackApk() {}
}
