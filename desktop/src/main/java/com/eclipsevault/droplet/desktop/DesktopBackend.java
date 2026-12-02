package com.eclipsevault.droplet.desktop;

import com.google.gson.JsonObject;

interface DesktopBackend extends AutoCloseable {
    Object command(String action, JsonObject request) throws Exception;
    boolean closeToTray();
    boolean idleExit();
    String trayText();
    @Override void close();
}
