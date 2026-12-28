
// package vn.websiteRobot.Service;

// import jakarta.annotation.PreDestroy;

// import org.springframework.beans.factory.annotation.Value;
// import org.springframework.boot.ApplicationArguments;
// import org.springframework.boot.ApplicationRunner;
// import org.springframework.stereotype.Component;

// import java.io.BufferedReader;
// import java.io.IOException;
// import java.io.InputStreamReader;
// import java.net.InetSocketAddress;
// import java.net.Socket;
// import java.nio.file.Files;
// import java.nio.file.Path;
// import java.util.List;
// import java.util.concurrent.CopyOnWriteArrayList;
// import java.util.concurrent.TimeUnit;

// // - Process: đại diện cho một chương trình đang chạy trên hệ điều hành.
// // - ProcessBuilder: dùng để tạo và khởi chạy một chương trình bên ngoài Java.
// // - ProcessManager: class Java chịu trách nhiệm khởi động, theo dõi và dừng các chương trình AI.
// @Component
// public class ProcessManager implements ApplicationRunner {

//   private record ManagedProcess(String name, Process process) {
//   }

//   private final List<ManagedProcess> processes = new CopyOnWriteArrayList<>();

//   @Value("${robomate.whisper.enabled:true}")
//   private boolean whisperEnabled;

//   @Value("${robomate.whisper.directory}")
//   private String whisperDirectory;

//   @Value("${robomate.whisper.executable}")
//   private String whisperExecutable;

//   @Value("${robomate.whisper.model}")
//   private String whisperModel;

//   @Value("${robomate.whisper.port:8081}")
//   private int whisperPort;

//   @Value("${robomate.whisper.threads:4}")
//   private int whisperThreads;

//   @Value("${robomate.supertonic.enabled:true}")
//   private boolean supertonicEnabled;

//   @Value("${robomate.supertonic.directory}")
//   private String supertonicDirectory;

//   @Value("${robomate.supertonic.executable}")
//   private String supertonicExecutable;

//   @Value("${robomate.supertonic.port:7788}")
//   private int supertonicPort;

//   @Value("${robomate.fastapi.enabled:true}")
//   private boolean fastApiEnabled;

//   @Value("${robomate.fastapi.directory}")
//   private String fastApiDirectory;

//   @Value("${robomate.fastapi.executable}")
//   private String fastApiExecutable;

//   @Value("${robomate.fastapi.port:8000}")
//   private int fastApiPort;

//   @Value("${robomate.services.startup-timeout:90}")
//   private int startupTimeout;

//   @Override
//   public void run(ApplicationArguments args) {

//     System.out.println("\n==================================");
//     System.out.println("       ROBOMATE AI SERVICES");
//     System.out.println("==================================");

//     try {

//       // 1. Start Whisper
//       if (whisperEnabled) {
//         startWhisper();
//       }

//       // 2. Start Supertonic
//       if (supertonicEnabled) {
//         startSupertonic();
//       }

//       // 3. Start FastAPI
//       if (fastApiEnabled) {
//         startFastAPI();
//       }

//       System.out.println("\n==================================");
//       System.out.println(" ALL AI SERVICES ARE READY!");
//       System.out.println("==================================\n");

//     } catch (Exception e) {

//       System.err.println(
//           "Failed to initialize RoboMate AI Services!");

//       stopServices();

//       throw new IllegalStateException(
//           "Cannot start RoboMate AI Services", e);
//     }
//   }

//   // =====================================
//   // 1. WHISPER STT
//   // =====================================

//   private void startWhisper() throws Exception {
//     ensurePortAvailable("Whisper", whisperPort);

//     startService(
//         "Whisper",
//         whisperDirectory,
//         whisperExecutable,
//         "-m", whisperModel,
//         "--host", "127.0.0.1",
//         "--port", String.valueOf(whisperPort),
//         "-t", String.valueOf(whisperThreads),
//         "--convert");

//     waitForPort("Whisper", whisperPort);
//   }

//   // =====================================
//   // 2. SUPERTONIC TTS
//   // =====================================

//   private void startSupertonic() throws Exception {
//     ensurePortAvailable("Supertonic", supertonicPort);

//     startService(
//         "Supertonic",
//         supertonicDirectory,
//         supertonicExecutable,
//         "serve",
//         "--host", "127.0.0.1",
//         "--port", String.valueOf(supertonicPort));

//     waitForPort("Supertonic", supertonicPort);
//   }

//   // =====================================
//   // 3. FASTAPI
//   // =====================================

//   private void startFastAPI() throws Exception {
//     ensurePortAvailable("FastAPI", fastApiPort);

//     startService(
//         "FastAPI",
//         fastApiDirectory,
//         fastApiExecutable,
//         "main:app",
//         "--host", "0.0.0.0",
//         "--port", String.valueOf(fastApiPort));

//     waitForPort("FastAPI", fastApiPort);
//   }

//   // =====================================
//   // START PROCESS
//   // =====================================

//   private void startService(
//       String name,
//       String directory,
//       String executable,
//       String... arguments) throws IOException {

//     Path workingDirectory = Path.of(directory);
//     Path executablePath = Path.of(executable);

//     if (!Files.isDirectory(workingDirectory)) {
//       throw new IOException(
//           name + " directory not found: " + directory);
//     }

//     if (!Files.isRegularFile(executablePath)
//         || !Files.isExecutable(executablePath)) {
//       throw new IOException(
//           name + " executable not found or not executable: "
//               + executable);
//     }

//     if (name.equals("Whisper")
//         && !Files.isRegularFile(Path.of(whisperModel))) {
//       throw new IOException(
//           "Whisper model not found: " + whisperModel);
//     }

//     List<String> command = new java.util.ArrayList<>();

//     command.add(executable);

//     command.addAll(List.of(arguments));

//     ProcessBuilder builder = new ProcessBuilder(command);

//     builder.directory(workingDirectory.toFile());

//     builder.redirectErrorStream(true);

//     Process process = builder.start();

//     processes.add(new ManagedProcess(name, process));

//     // Read logs in a separate thread
//     Thread logThread = new Thread(() -> {

//       try (BufferedReader reader = new BufferedReader(
//           new InputStreamReader(process.getInputStream()))) {

//         String line;

//         while ((line = reader.readLine()) != null) {

//           System.out.println(
//               "[" + name + "] " + line);
//         }

//       } catch (IOException e) {

//         System.err.println(
//             "[" + name + "] Log reading stopped.");
//       }

//     });

//     logThread.setName(name + "-log-reader");
//     logThread.setDaemon(true);
//     logThread.start();

//     System.out.println(
//         "[" + name + "] Process started. PID: "
//             + process.pid());
//   }

//   // =====================================
//   // WAIT UNTIL SERVICE IS AVAILABLE
//   // =====================================

//   private void waitForPort(String name, int port)
//       throws Exception {

//     long deadline = System.nanoTime()
//         + TimeUnit.SECONDS.toNanos(startupTimeout);

//     while (System.nanoTime() < deadline) {

//       ManagedProcess managed = processes.stream()
//           .filter(p -> p.name().equals(name))
//           .findFirst()
//           .orElseThrow();

//       if (!managed.process().isAlive()) {
//         throw new IllegalStateException(
//             name + " exited unexpectedly.");
//       }

//       try (Socket socket = new Socket()) {

//         socket.connect(
//             new InetSocketAddress("127.0.0.1", port),
//             1000);

//         System.out.println(
//             "[" + name + "] Ready on port " + port);

//         return;

//       } catch (IOException ignored) {

//         Thread.sleep(500);
//       }
//     }

//     throw new IllegalStateException(
//         name + " did not start within "
//             + startupTimeout + " seconds.");
//   }

//   private void ensurePortAvailable(String name, int port)
//       throws IOException {

//     try (Socket socket = new Socket()) {

//       socket.connect(
//           new InetSocketAddress("127.0.0.1", port),
//           1000);

//       throw new IllegalStateException(
//           name + " port " + port + " is already in use!");

//     } catch (java.net.ConnectException ignored) {
//       // Port is available
//     }
//   }
//   // =====================================
//   // STOP ALL SERVICES
//   // =====================================

//   @PreDestroy
//   public void stopServices() {

//     System.out.println("\n==================================");
//     System.out.println(" STOPPING ROBOMATE AI SERVICES");
//     System.out.println("==================================");

//     // Dừng theo thứ tự ngược với khởi chạy:
//     // FastAPI -> Supertonic -> Whisper

//     for (int i = processes.size() - 1; i >= 0; i--) {

//       ManagedProcess managed = processes.get(i);

//       Process process = managed.process();

//       System.out.println(
//           "[" + managed.name() + "] Stopping...");

//       // Lấy danh sách tiến trình con trước khi dừng
//       List<ProcessHandle> descendants = process.toHandle()
//           .descendants()
//           .toList();

//       // Dừng tiến trình con trước
//       for (ProcessHandle child : descendants) {

//         if (child.isAlive()) {
//           child.destroy();
//         }
//       }

//       // Chờ tiến trình con kết thúc
//       for (ProcessHandle child : descendants) {

//         waitForProcessHandle(child, 3);
//       }

//       // Dừng tiến trình chính
//       if (process.isAlive()) {

//         process.destroy();

//         try {

//           if (!process.waitFor(5, TimeUnit.SECONDS)) {

//             System.out.println(
//                 "[" + managed.name()
//                     + "] Force stopping...");

//             process.destroyForcibly();

//             process.waitFor(3, TimeUnit.SECONDS);
//           }

//         } catch (InterruptedException e) {

//           Thread.currentThread().interrupt();

//           process.destroyForcibly();
//         }
//       }

//       // Kiểm tra trạng thái cuối cùng
//       if (process.isAlive()) {

//         System.err.println(
//             "[" + managed.name()
//                 + "] WARNING: Process is still running!");

//       } else {

//         System.out.println(
//             "[" + managed.name() + "] Stopped.");
//       }
//     }

//     processes.clear();

//     System.out.println("==================================");
//     System.out.println(" ALL MANAGED SERVICES STOPPED");
//     System.out.println("==================================\n");
//   }

//   // =====================================
//   // WAIT FOR CHILD PROCESS
//   // =====================================

//   private void waitForProcessHandle(
//       ProcessHandle process,
//       int timeoutSeconds) {

//     long deadline = System.nanoTime()
//         + TimeUnit.SECONDS.toNanos(timeoutSeconds);

//     try {

//       while (process.isAlive()
//           && System.nanoTime() < deadline) {

//         Thread.sleep(100);
//       }

//       if (process.isAlive()) {

//         process.destroyForcibly();

//         while (process.isAlive()
//             && System.nanoTime() < deadline
//                 + TimeUnit.SECONDS.toNanos(2)) {

//           Thread.sleep(100);
//         }
//       }

//     } catch (InterruptedException e) {

//       Thread.currentThread().interrupt();

//       if (process.isAlive()) {
//         process.destroyForcibly();
//       }
//     }
//   }

// }
