package com.eclipsevault.droplet.desktop;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.win32.StdCallLibrary;
import java.io.IOException;
import java.lang.ref.Reference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

public final class WindowsEngineService {
    public static final String NAME = "DropletRemote";
    private static final int START_PENDING = 2, STOP_PENDING = 3, RUNNING = 4, STOPPED = 1;
    private static final int ACCEPT_STOP_AND_SHUTDOWN = 1 | 4;
    private final Advapi api;
    private final Path profile;
    private final CountDownLatch stop = new CountDownLatch(1);
    private Pointer control;
    private final ServiceMain main = this::run;
    private final ServiceControlHandler handler = this::handle;

    public interface Advapi extends StdCallLibrary {
        boolean StartServiceCtrlDispatcherW(ServiceEntry[] table);
        Pointer RegisterServiceCtrlHandlerExW(WString name, ServiceControlHandler handler, Pointer context);
        boolean SetServiceStatus(Pointer handle, ServiceStatus status);
    }

    public interface ServiceMain extends StdCallLibrary.StdCallCallback {
        void invoke(int count, Pointer arguments);
    }

    public interface ServiceControlHandler extends StdCallLibrary.StdCallCallback {
        int invoke(int code, int event, Pointer data, Pointer context);
    }

    @Structure.FieldOrder({"name", "callback"})
    public static final class ServiceEntry extends Structure {
        public WString name;
        public ServiceMain callback;
    }

    @Structure.FieldOrder({"type", "state", "accepted", "exit", "specific", "checkpoint", "wait"})
    public static final class ServiceStatus extends Structure {
        public int type, state, accepted, exit, specific, checkpoint, wait;
    }

    static void dispatch(Path path) {
        if (!path.isAbsolute()) throw new IllegalArgumentException("An absolute profile path is required");
        var service = new WindowsEngineService(path.normalize());
        var table = (ServiceEntry[]) new ServiceEntry().toArray(2);
        table[0].name = new WString(NAME);
        table[0].callback = service.main;
        table[0].write();
        table[1].write();
        if (!service.api.StartServiceCtrlDispatcherW(table)) {
            throw new IllegalStateException("Windows could not start the Droplet service (error " + Native.getLastError() + ")");
        }
        Reference.reachabilityFence(service);
    }

    private WindowsEngineService(Path profile) {
        this.profile = profile;
        api = Native.load("Advapi32", Advapi.class);
    }

    private void run(int count, Pointer arguments) {
        control = api.RegisterServiceCtrlHandlerExW(new WString(NAME), handler, null);
        if (control == null) return;
        report(START_PENDING, 0, 1, 45_000);
        int exit = 0;
        try {
            if (!Files.exists(profile.resolve(DesktopServiceBridge.ENABLED))) throw new IOException("Remote service is not enabled");
            try (var engine = new DesktopSession(profile, (title, body) -> {}, true);
                 var bridge = new DesktopServiceBridge(profile, engine)) {
                report(RUNNING, 0, 0, 0);
                stop.await();
            }
        } catch (Exception failed) {
            exit = 1064; // Windows service exception. The SCM recovery policy restarts it.
            System.err.println("Droplet service startup or operation failed: " + failed.getClass().getSimpleName());
        } finally {
            report(STOPPED, exit, 0, 0);
        }
    }

    private int handle(int code, int event, Pointer data, Pointer context) {
        if (code == 1 || code == 5) {
            report(STOP_PENDING, 0, 1, 30_000);
            stop.countDown();
            return 0;
        }
        return code == 4 ? 0 : 120;
    }

    private void report(int state, int error, int checkpoint, int wait) {
        var status = new ServiceStatus();
        status.type = 16;
        status.state = state;
        status.accepted = state == RUNNING ? ACCEPT_STOP_AND_SHUTDOWN : 0;
        status.exit = error;
        status.checkpoint = checkpoint;
        status.wait = wait;
        api.SetServiceStatus(control, status);
    }
}
