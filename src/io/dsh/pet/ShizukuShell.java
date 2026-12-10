package io.dsh.pet;

import android.os.IBinder;
import android.os.ParcelFileDescriptor;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;

/** 仅在用户已安装并授权 Shizuku 时执行只读/应用级 shell 命令。 */
public final class ShizukuShell {
    private ShizukuShell() {}

    public static boolean ready() {
        try {
            return Shizuku.pingBinder()
                    && Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static String run(String command) {
        if (!ready()) return "Shizuku 未运行或未授权";
        IRemoteProcess p = null;
        try {
            IBinder binder = Shizuku.getBinder();
            if (binder == null) return "Shizuku binder 不可用";
            IShizukuService service = IShizukuService.Stub.asInterface(binder);
            p = service.newProcess(new String[]{"sh", "-c", command}, null, null);
            String out = read(new ParcelFileDescriptor.AutoCloseInputStream(p.getInputStream()));
            String err = read(new ParcelFileDescriptor.AutoCloseInputStream(p.getErrorStream()));
            int code = p.waitFor();
            StringBuilder sb = new StringBuilder(out);
            if (!err.isEmpty()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append("[stderr]\n").append(err);
            }
            sb.append("\n[exit=").append(code).append(']');
            return sb.toString().trim();
        } catch (Throwable t) {
            return "执行失败：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
        } finally {
            if (p != null) try { p.destroy(); } catch (Throwable ignored) {}
        }
    }

    private static String read(InputStream in) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8").trim();
        } catch (Throwable t) {
            return "";
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
    }
}
