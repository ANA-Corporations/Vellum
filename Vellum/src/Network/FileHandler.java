import java.io.*;
import java.util.function.BiConsumer;

public class FileHandler {

    public static void sendFile(File file, DataOutputStream out) throws IOException {
        FileInputStream fileIn = new FileInputStream(file);
        byte[] buffer = new byte[4096];
        int bytesRead;
        while ((bytesRead = fileIn.read(buffer)) != -1) {
            out.write(buffer, 0, bytesRead);
        }
        fileIn.close();
        out.flush();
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