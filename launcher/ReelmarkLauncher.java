import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Desktop launcher for Reelmark (an Android app): runs the real app on a connected phone or
 *  emulator through adb. Nothing is drawn on the desktop, so it never takes focus.
 *
 *  java -jar build/libs/reelmark-launcher.jar                    install (if built) and start the app
 *  java -jar build/libs/reelmark-launcher.jar --screenshot x.png start it, wait ~120 frames after the
 *                                                                camera is up, save the phone's screen
 *  java -jar build/libs/reelmark-launcher.jar --self-test x.json run the in-app self-test, save its result
 *
 *  adb: $ADB, $ANDROID_HOME/platform-tools, F:/Android/Sdk/platform-tools, or PATH (the SDK's
 *  own adb first: a second adb build on the PATH would kill its server).
 *  Device: $EMU_SERIAL, else an attached emulator (emulator-5554 first; emulator-5562 is never
 *  used). A real phone is never chosen by itself, only named in $EMU_SERIAL: nothing is
 *  installed on a phone that happens to be plugged in. With no emulator running, the launcher
 *  starts the project's 4K AVD (its local name in $REELMARK_AVD; without it, the only AVD that
 *  `emulator -list-avds` prints, and with several it refuses and says how to set the name, #466)
 *  with a hidden window, so it never takes focus, and waits for its cameras.
 *
 *  The self-test is the app's own (SelfTest.kt): it opens the camera as a person would, steps
 *  through the lenses (move), records a short take (act) and reads the readouts back (hud), and
 *  writes {"version": 1, "steps": [...]}; the launcher waits for that file (up to 4 minutes: an
 *  emulator that has run a long time is slow) and starts the test once more if the first launch
 *  was dropped (Android restarts an app when it applies its theme just after a boot).
 */
public final class ReelmarkLauncher {
    static final String PKG = "app.reelmark.camera";
    static final String ACT = PKG + "/.CineActivity";
    static String adb;
    static String serial;

    public static void main(String[] args) throws Exception {
        adb = findAdb();
        serial = findDevice();
        if (serial == null)
            serial = startEmulator();   // nothing connected: start the test phone, hidden
        if (serial == null) {
            System.err.println("No Android device or emulator is connected (adb devices), and none could be started.");
            System.exit(2);
        }
        installIfBuilt();
        if (args.length >= 2 && args[0].equals("--screenshot")) {
            screenshot(new File(args[1]));
        } else if (args.length >= 2 && args[0].equals("--self-test")) {
            selfTest(new File(args[1]));
        } else {
            run("shell", "am", "start", "-W", "-n", ACT);
        }
    }

    static void screenshot(File out) throws Exception {
        run("shell", "am", "force-stop", PKG);
        run("shell", "am", "start", "-W", "-n", ACT, "--ez", "skip_onboarding", "true");
        Thread.sleep(3000);   // camera up (~0.5 s) plus about 120 frames
        byte[] png = runBytes("exec-out", "screencap", "-p");
        if (png.length < 1000)
            throw new IOException("screen capture failed");
        if (out.getAbsoluteFile().getParentFile() != null)
            out.getAbsoluteFile().getParentFile().mkdirs();
        Files.write(out.toPath(), png);
        System.out.println("saved " + out + " (" + png.length + " bytes)");
    }

    static void selfTest(File out) throws Exception {
        // each run has its own result name, so an old result can never be read as new
        String name = "selftest_" + System.currentTimeMillis() + ".json";
        String remote = "/sdcard/Android/data/" + PKG + "/files/" + name;
        run("shell", "am", "force-stop", PKG);
        run("logcat", "-c");
        start(name);
        boolean restarted = false;
        long t0 = System.currentTimeMillis();
        while (System.currentTimeMillis() - t0 < SELF_TEST_MS) {
            Thread.sleep(1000);
            byte[] data = runBytes("exec-out", "cat", remote);
            String s = new String(data, "UTF-8").trim();
            if (s.startsWith("{") && s.endsWith("}")) {
                if (out.getAbsoluteFile().getParentFile() != null)
                    out.getAbsoluteFile().getParentFile().mkdirs();
                Files.write(out.toPath(), data);
                System.out.println(s);
                return;
            }
            // no step reported 40 s after the start: the launch was dropped (an app restart by the
            // system just after a boot); start the test once more, under a new name
            if (!restarted && System.currentTimeMillis() - t0 > 40_000 &&
                    !new String(runBytes("logcat", "-d", "-s", "SelfTest:I"), "UTF-8").contains("SelfTest")) {
                restarted = true;
                name = "selftest_" + System.currentTimeMillis() + ".json";
                remote = "/sdcard/Android/data/" + PKG + "/files/" + name;
                System.out.println("The self-test hasn't begun after 40 s: starting it again.");
                run("shell", "am", "force-stop", PKG);
                start(name);
            }
        }
        throw new IOException("the self-test did not finish within " + SELF_TEST_MS / 1000 + " s");
    }

    /** The longest wait for the self-test's result: it takes about 30 s, longer on a busy emulator. */
    static final long SELF_TEST_MS = 240_000;

    /** Starts the app with its self-test; its first-run screen counts as seen (debug builds). */
    static void start(String name) throws Exception {
        run("shell", "am", "start", "-n", ACT, "--es", "self_test", name, "--ez", "skip_onboarding", "true");
    }

    static void installIfBuilt() throws Exception {
        File apk = new File("build/outputs/apk/debug/reelmark-debug.apk");
        if (!apk.exists())
            apk = new File(new File(ReelmarkLauncher.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                    .getParentFile().getParentFile(), "outputs/apk/debug/reelmark-debug.apk");
        if (apk.exists()) {
            // a failed install must not go unnoticed: the old build would run instead (#74)
            // -g: the camera, microphone and media permissions granted, so a fresh install opens the camera
            List<String> cmd = new ArrayList<>(Arrays.asList(adb, "-s", serial, "install", "-r", "-g", apk.getAbsolutePath()));
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), "UTF-8");
            int code = p.waitFor();
            System.out.print(out);
            if (code != 0 || !out.contains("Success")) {
                System.err.println("Installing " + apk + " failed (adb exit " + code + ").");
                System.exit(3);
            }
        }
    }

    static String findAdb() {
        List<String> c = new ArrayList<>();
        if (System.getenv("ADB") != null) c.add(System.getenv("ADB"));
        if (System.getenv("ANDROID_HOME") != null) c.add(System.getenv("ANDROID_HOME") + "/platform-tools/adb.exe");
        if (System.getenv("ANDROID_HOME") != null) c.add(System.getenv("ANDROID_HOME") + "/platform-tools/adb");
        if (System.getenv("ANDROID_SDK_ROOT") != null) c.add(System.getenv("ANDROID_SDK_ROOT") + "/platform-tools/adb.exe");
        if (System.getenv("ANDROID_SDK_ROOT") != null) c.add(System.getenv("ANDROID_SDK_ROOT") + "/platform-tools/adb");
        c.add("F:/Android/Sdk/platform-tools/adb.exe");
        for (String p : c)
            if (new File(p).exists()) return p;
        return "adb";
    }

    /** A device left over from other work that is never used (see docs/EMULATOR.md). */
    static final String IGNORED = "emulator-5562";

    /** The emulator the checks run on when it is there. */
    static final String PREFERRED = "emulator-5554";

    static String findDevice() throws Exception {
        if (System.getenv("EMU_SERIAL") != null) return System.getenv("EMU_SERIAL");
        String list = new String(exec(Arrays.asList(adb, "devices")), "UTF-8");
        String any = null;
        for (String line : list.split("\\R")) {
            String[] p = line.trim().split("\\s+");
            // emulators only: a phone that happens to be plugged in is never touched
            if (p.length == 2 && p[1].equals("device") && p[0].startsWith("emulator-") && !p[0].equals(IGNORED)) {
                if (p[0].equals(PREFERRED)) return p[0];
                if (any == null) any = p[0];
            }
        }
        return any;
    }

    /** The Android SDK folder: $ANDROID_HOME / $ANDROID_SDK_ROOT if it has an emulator, else
     *  F:/Android/Sdk (the user-level ANDROID_HOME may point at an old SDK). */
    static File sdk() {
        for (String v : new String[]{System.getenv("ANDROID_HOME"), System.getenv("ANDROID_SDK_ROOT"), "F:/Android/Sdk"})
            if (v != null && new File(v, "emulator/emulator.exe").exists() || v != null && new File(v, "emulator/emulator").exists())
                return new File(v);
        return null;
    }

    /** Starts the test emulator when nothing is connected, without a visible window (it never
     *  takes focus or covers anything; -qt-hide-window keeps the GPU drawing, unlike
     *  -no-window), and waits until it has booted and its cameras are up. The emulator keeps
     *  running afterwards, so the next check is quick. Returns its serial, or null. */
    /** The AVDs [list] names (what `emulator -list-avds` prints; lines with spaces are the
     *  emulator's own notes, not names). */
    static java.util.List<String> avdNames(String list) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String a : list.split("\\R"))
            if (!a.isBlank() && !a.trim().contains(" "))
                out.add(a.trim());
        return out;
    }

    /** Why no AVD can be chosen (1.1.8, #466): $REELMARK_AVD ([env]) unset and several AVDs in
     *  [list], so taking the first would start whichever sorts first, maybe without the 4K screen
     *  and the lens overlay; null when one can be chosen. */
    static String avdRefusal(String env, String list) {
        if (env != null && !env.isBlank())
            return null;
        java.util.List<String> names = avdNames(list);
        if (names.size() <= 1)
            return null;
        return "Several AVDs are installed (" + String.join(", ", names) + ") and REELMARK_AVD is not set, so the launcher "
                + "doesn't guess. Set it once to the project's 4K AVD: on Windows `setx REELMARK_AVD <name>` (a new "
                + "terminal then has it), in Git Bash or Linux `export REELMARK_AVD=<name>` in ~/.bashrc. See docs/EMULATOR.md.";
    }

    /** The AVD to start (1.1.6, #460; 1.1.8, #466): [env] ($REELMARK_AVD, the project's 4K AVD's
     *  local name) when set, else the only AVD in [list]; null for none, or when several are
     *  installed and none is named ([avdRefusal] says why). No name is built in. */
    static String pickAvd(String env, String list) {
        if (env != null && !env.isBlank())
            return env.trim();
        java.util.List<String> names = avdNames(list);
        return names.size() == 1 ? names.get(0) : null;
    }

    static String startEmulator() throws Exception {
        File sdk = sdk();
        if (sdk == null)
            return null;
        File exe = new File(sdk, "emulator/emulator.exe");
        if (!exe.exists())
            exe = new File(sdk, "emulator/emulator");
        String env = System.getenv("REELMARK_AVD");
        String list = "";
        if (env == null || env.isBlank()) {
            ProcessBuilder lb = new ProcessBuilder(exe.getPath(), "-list-avds");
            lb.environment().put("ANDROID_HOME", sdk.getPath());
            list = new String(lb.start().getInputStream().readAllBytes(), "UTF-8");
        }
        String why = avdRefusal(env, list);
        if (why != null) {
            System.out.println(why);
            return null;
        }
        String avd = pickAvd(env, list);
        if (avd == null)
            return null;
        System.out.println("No device connected: starting the emulator " + avd + " (hidden window)...");
        // -writable-system: the extra front lenses live in a system overlay (docs/EMULATOR.md)
        // software rendering (1.4.2): the host GPU path hung the emulator again and again (1.3.0), and every check since
        // has run on -gpu swiftshader_indirect. A cold boot still takes minutes: the checks are run on a running emulator
        ProcessBuilder pb = new ProcessBuilder(exe.getPath(), "-avd", avd, "-writable-system",
                "-qt-hide-window", "-no-boot-anim", "-gpu", "swiftshader_indirect");
        pb.environment().put("ANDROID_HOME", sdk.getPath());   // in this process only
        pb.environment().put("ANDROID_SDK_ROOT", sdk.getPath());
        File log = new File(System.getProperty("java.io.tmpdir"), "reelmark-emulator.log");
        pb.redirectErrorStream(true).redirectOutput(log);
        pb.start();
        long until = System.currentTimeMillis() + 300_000;
        String found = null;
        while (System.currentTimeMillis() < until) {
            Thread.sleep(3000);
            found = findDevice();
            if (found == null)
                continue;
            serial = found;
            String booted = new String(runBytes("shell", "getprop", "sys.boot_completed"), "UTF-8").trim();
            if (!booted.equals("1"))
                continue;
            // the boot rule restarts the camera service after boot; wait for the cameras
            String cams = new String(runBytes("shell", "dumpsys", "media.camera"), "UTF-8");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("Number of camera devices: (\\d+)").matcher(cams);
            if (m.find() && Integer.parseInt(m.group(1)) > 0) {
                Thread.sleep(2000);   // let the home screen settle
                System.out.println("Emulator " + found + " is ready.");
                return found;
            }
        }
        System.err.println("The emulator did not become ready within 5 minutes (log: " + log + ").");
        return null;
    }

    static void run(String... a) throws Exception {
        System.out.print(new String(runBytes(a), "UTF-8"));
    }

    static byte[] runBytes(String... a) throws Exception {
        List<String> cmd = new ArrayList<>(Arrays.asList(adb, "-s", serial));
        cmd.addAll(Arrays.asList(a));
        return exec(cmd);
    }

    static byte[] exec(List<String> cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (InputStream in = p.getInputStream()) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        }
        p.waitFor();
        return bo.toByteArray();
    }
}
