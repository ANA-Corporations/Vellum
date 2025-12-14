import java.io.*;
import java.util.function.BiConsumer;

public class FileHandler {

    // ✅ NAYA sendFile METHOD (3 ARGUMENTS KE SAATH)
    public static void sendFile(File file, DataOutputStream output, BiConsumer<Long, Long> progressMonitor) throws IOException {
        try (FileInputStream fis = new FileInputStream(file)) {
            long totalSent = 0;
            long fileSize = file.length();
            byte[] buffer = new byte[4196];
            int bytesRead;

            while ((bytesRead = fis.read(buffer)) > 0) {
                output.write(buffer, 0, bytesRead);
                output.flush();
                totalSent += bytesRead;

                // PROGRESS MONITOR CALL
                if (progressMonitor != null) {
                    progressMonitor.accept(totalSent, fileSize);
                }
            }
        }
    }

    // UPDATED: Now accepts a Callback (readBytes, totalBytes)
    public static void receiveFile(String savePath, DataInputStream in, long size, BiConsumer<Long, Long> onProgress) throws IOException {
        File file = new File(savePath);
        if (file.getParentFile() != null) file.getParentFile().mkdirs();

        try (FileOutputStream fos = new FileOutputStream(savePath)) {
            byte[] buffer = new byte[4096];
            long totalRead = 0;
            int read;

            while (totalRead < size) {
                int bytesRemaining = (int) (size - totalRead);
                int bytesToRead = Math.min(buffer.length, bytesRemaining);

                read = in.read(buffer, 0, bytesToRead);
                if (read == -1) throw new IOException("File stream ended prematurely");

                fos.write(buffer, 0, read);
                totalRead += read;

                // REPORT PROGRESS
                if (onProgress != null) {
                    onProgress.accept(totalRead, size);
                }
            }
            fos.flush();
        }
    }
}