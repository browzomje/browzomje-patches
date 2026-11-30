#!/usr/bin/env python3
"""Exercise the production scheduling methods with a synthetic JobScheduler."""
from pathlib import Path
import subprocess
import tempfile

source = (Path(__file__).resolve().parents[2]
          / "extensions/extension/src/main/java/app/template/extension/pinterest/PinDownloadQueue.java")
text = source.read_text()
enqueue = text[text.index("    static String add("):text.index("    static void resume(")]
methods = text[text.index("    static void resume("):text.index("    static boolean drain(")]

methods += text[text.index("    private static boolean hasPendingDownloads("):
                text.index("    static void completed(")]

fixture = r"""
package app.browzomje.extension.pinterest;
import java.util.List;
import java.util.Map;

class ScheduleTest {
    static class BoardDownloadQueue {static void resume(Context c){}}
    static class DownloadMonitor {static void resume(Context c){}}
    static final int JOB_ID = 123;
    static final Map<String, Runnable> CALLBACKS = new java.util.HashMap<>();
    static final java.util.Queue<Runnable> work = new java.util.ArrayDeque<>();
    static final java.util.concurrent.Executor INTERACTIVE = work::add;
    interface Active { boolean get(); }
    static String safe(String folder) { return folder; }
    static void drain(Context context, Active active, String key) {
        check(active.get(), "interactive worker is active");
        check(context.records.containsKey(key), "worker sees the persisted request");
        context.drained.add(key);
    }
    static class JSONObject {
        static final java.util.List<Map<String,Object>> saved = new java.util.ArrayList<>();
        final Map<String,Object> values = new java.util.HashMap<>();
        JSONObject put(String key, Object value) { values.put(key,value);return this; }
        public String toString() { saved.add(new java.util.HashMap<>(values));return "{}"; }
    }
    static class Build {
        static class VERSION { static int SDK_INT = 34; }
    }
    static class PinDownloadJob {}
    record ComponentName(Context context, Class<?> service) {}
    static class MorpheLog {
        static final String BOARD = "board";
        static void i(String tag, String message) {}
        static void w(String tag, String message, Exception failure) {}
    }
    record Preferences(Context context) {
        Map<String, ?> getAll() { return context.records; }
        Editor edit() { return new Editor(context); }
    }
    interface SharedPreferences { interface Editor { Editor putString(String k,String v);boolean commit(); } }
    record Editor(Context context) implements SharedPreferences.Editor {
        public Editor putString(String key, String value) {
            var updated = new java.util.HashMap<String, Object>(context.records);
            updated.put(key, value);
            context.records = updated;
            return this;
        }
        public boolean commit() { return true; }
    }
    static Preferences prefs(Context context) { return new Preferences(context); }
    static class Context {
        Map<String, ?> records = Map.of();
        final java.util.List<String> drained = new java.util.ArrayList<>();
        Context getApplicationContext() { return this; }
        static final String JOB_SCHEDULER_SERVICE = "jobscheduler";
        JobScheduler scheduler = new JobScheduler();
        Object getSystemService(String service) { return scheduler; }
    }
    record JobInfo(int id, boolean expedited, boolean persisted, boolean network) {
        static final int NETWORK_TYPE_ANY = 1, BACKOFF_POLICY_EXPONENTIAL = 1;
        int getId() { return id; }
        static class Builder {
            final int id;
            boolean expedited, persisted, network;
            Builder(int id, ComponentName service) { this.id = id; }
            Builder setRequiredNetworkType(int type) { network = type == NETWORK_TYPE_ANY; return this; }
            Builder setPersisted(boolean value) { persisted = value; return this; }
            Builder setBackoffCriteria(int delay, int policy) { return this; }
            Builder setExpedited(boolean value) {
                check(Build.VERSION.SDK_INT >= 31, "expedited API called on old Android");
                expedited = value;
                return this;
            }
            JobInfo build() { return new JobInfo(id, expedited, persisted, network); }
        }
    }
    static class JobScheduler {
        static final int RESULT_SUCCESS = 1;
        List<JobInfo> pending = List.of();
        final java.util.ArrayList<JobInfo> scheduled = new java.util.ArrayList<>();
        boolean outOfQuota, fail;
        List<JobInfo> getAllPendingJobs() { return pending; }
        int schedule(JobInfo info) {
            scheduled.add(info);
            return fail || (outOfQuota && info.expedited()) ? 0 : RESULT_SUCCESS;
        }
    }
    static void check(boolean ok, String detail) { if (!ok) throw new AssertionError(detail); }
    public static void main(String[] args) throws Exception {
        Context fast = new Context();
        schedule(fast, true);
        check(fast.scheduler.scheduled.equals(List.of(new JobInfo(JOB_ID, true, true, true))),
            "interactive work requests expedited, persisted network job");

        Context quota = new Context();
        quota.scheduler.outOfQuota = true;
        schedule(quota, true);
        check(quota.scheduler.scheduled.equals(List.of(
            new JobInfo(JOB_ID, true, true, true), new JobInfo(JOB_ID, false, true, true))),
            "quota rejection falls back to a regular persisted job");

        Context pending = new Context();
        pending.scheduler.pending = List.of(new JobInfo(JOB_ID, false, true, true));
        schedule(pending, true);
        check(pending.scheduler.scheduled.isEmpty(), "never replace the queue's existing job");

        pending.records = Map.of("task_previous", "{}");
        add(pending, "123", "https://example.test/image.jpg", 100, 100, "Pins", true, null);
        check(JSONObject.saved.getLast().get("directory").equals("Pinterest/Pins"), "default destination persisted before work");
        MorpheSettingsStore.folder = "Chosen/Images";
        add(pending, "456", "https://example.test/other.jpg", 100, 100, "Pins", true, null);
        check(JSONObject.saved.getLast().get("directory").equals("Chosen/Images"), "custom destination persisted before work");
        Map<String,Object> snapshot = JSONObject.saved.getLast();
        MorpheSettingsStore.folder = "Changed";
        check(snapshot.get("directory").equals("Chosen/Images"), "pending request retains selection");
        check(pending.scheduler.scheduled.isEmpty(), "leave a waiting job in place");
        check(work.size() == 2, "start a new foreground request while a previous job is pending");
        work.remove().run();
        work.remove().run();
        check(pending.drained.size() == 2 && !pending.drained.contains("task_previous"),
            "foreground worker handles only the new request");

        Context board = new Context();
        schedule(board);
        check(board.scheduler.scheduled.equals(List.of(new JobInfo(JOB_ID, false, true, true))),
            "board work uses a regular job");

        addBoard(board, List.<String[]>of(new String[]{"1","https://example.test/board.jpg","100","100"}), "Board_One", true);
        check(JSONObject.saved.getLast().get("directory").equals("Changed/Board_One"), "board destination persisted separately");
        addBoard(board, List.<String[]>of(new String[]{"2","https://example.test/frozen.jpg","100","100"}), "Board_One", true, "Original/Images");
        check(JSONObject.saved.getLast().get("directory").equals("Original/Images/Board_One"), "whole board keeps the folder selected when the batch started");
        MorpheSettingsStore.folder = "";

        Context recovered = new Context();
        recovered.records = Map.of("history_saved", "{}", "task_invalid", 1);
        resume(recovered);
        check(recovered.scheduler.scheduled.isEmpty(), "history and invalid records do not keep a job alive");
        recovered.records = Map.of("task_previous", "{\"manager\":123}");
        check(hasPendingDownloads(recovered), "handed-off downloads still need reconciliation");
        resume(recovered);
        check(recovered.scheduler.scheduled.equals(List.of(new JobInfo(JOB_ID, true, true, true))),
            "opening history can restart work for an existing download");

        Build.VERSION.SDK_INT = 30;
        Context older = new Context();
        schedule(older, true);
        check(older.scheduler.scheduled.equals(List.of(new JobInfo(JOB_ID, false, true, true))),
            "older Android uses a regular job");

        Context failure = new Context();
        failure.scheduler.fail = true;
        try {
            schedule(failure, true);
            throw new AssertionError("scheduler rejection must be reported");
        } catch (IllegalStateException expected) {}
        System.out.println("PASS download scheduling: immediate, quota fallback, existing job, board, legacy and rejection");
    }
"""
with tempfile.TemporaryDirectory() as work:
    java = Path(work) / "ScheduleTest.java"
    java.write_text(fixture + enqueue + methods + "}\n")
    environment=Path(work)/"Environment.java"
    environment.write_text('package android.os;public class Environment {public static final String DIRECTORY_DOWNLOADS="Download";public static java.io.File getExternalStoragePublicDirectory(String d){return new java.io.File(d);}}')
    store=Path(work)/"MorpheSettingsStore.java"
    store.write_text('package app.browzomje.extension.pinterest;class MorpheSettingsStore {static String folder="";static String downloadFolder(){return folder;}static String normalizeDownloadFolder(String value){return value;}}')
    location=source.with_name("DownloadLocation.java")
    subprocess.run(["javac","-d",work,str(java),str(environment),str(store),str(location)],check=True)
    subprocess.run(["java","-cp",work,"app.browzomje.extension.pinterest.ScheduleTest"], check=True, timeout=20)
