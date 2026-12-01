package com.eclipsevault.droplet.desktop;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;

final class WindowsFrame {
    public interface User32 extends StdCallLibrary {
        Pointer FindWindowW(Pointer className, WString title);
        int GetWindowThreadProcessId(Pointer window, IntByReference process);
    }

    public interface Dwm extends StdCallLibrary {
        int DwmSetWindowAttribute(Pointer window, int attribute, IntByReference value, int size);
    }

    record Palette(boolean dark, String background, String text, String border) {
        void apply(String title) {
            if (!System.getProperty("os.name", "").startsWith("Windows")) return;
            try {
                var user = Native.load("user32", User32.class);
                var window = user.FindWindowW(null, new WString(title));
                var process = new IntByReference();
                if (window == null) return;
                user.GetWindowThreadProcessId(window, process);
                if (Integer.toUnsignedLong(process.getValue()) != ProcessHandle.current().pid()) return;
                var dwm = Native.load("dwmapi", Dwm.class);
                var mode = new IntByReference(dark ? 1 : 0);
                if (dwm.DwmSetWindowAttribute(window, 20, mode, 4) != 0) {
                    dwm.DwmSetWindowAttribute(window, 19, mode, 4);
                }
                dwm.DwmSetWindowAttribute(window, 34, color(border), 4);
                dwm.DwmSetWindowAttribute(window, 35, color(background), 4);
                dwm.DwmSetWindowAttribute(window, 36, color(text), 4);
            } catch (LinkageError | RuntimeException ignored) {
                // Older Windows builds retain their standard title bar.
            }
        }
    }

    private static IntByReference color(String value) {
        if (!value.matches("#[0-9a-fA-F]{6}")) return new IntByReference(-1);
        int rgb = Integer.parseInt(value.substring(1), 16);
        return new IntByReference(((rgb & 0xff) << 16) | (rgb & 0xff00) | (rgb >>> 16));
    }
}
