import java.io.*;
import java.util.function.BiConsumer;
/**
 * A static utility class designed to handle blocking binary file transfers.
 * <p>
 * This class abstracts the low-level logic of stream reading/writing and ensures
 * that large files are transferred in efficient 1MB chunks to prevent memory overflows.
 * It also supports real-time progress monitoring via functional callbacks.
 */
public class FileHandler {
    /**
     * Reads a local file and streams it over the network to a specified output stream.
     * <p>
     * This method utilizes a 1MB buffer to read the file in chunks. During the transfer,
     * it invokes the provided {@code progressMonitor} callback after every chunk is written,
     * allowing the UI to update progress bars in real-time.
     *
     * @param file            The local {@link File} object to be uploaded.
     * @param output          The {@link DataOutputStream} connected to the network socket.
     * @param progressMonitor A callback accepting {@code (bytesSent, totalBytes)} to track progress.
     * Can be {@code null} if tracking is not required.
     * @throws IOException If the file cannot be read or the network connection fails during transmission.
     */
    public static void sendFile(File file, DataOutputStream output, BiConsumer<Long, Long> progressMonitor) throws IOException {
        try (FileInputStream fis = new FileInputStream(file)) {
            long totalSent = 0;
            long fileSize = file.length();
            byte[] buffer = new byte[1048576];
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
    /**
     * Downloads data from a network stream and saves it to a specified local path.
     * <p>
     * <b>Key Features:</b>
     * <ul>
     * <li><b>Exact Read:</b> Reads exactly {@code size} bytes from the stream. This prevents the
     * handler from accidentally reading subsequent packets (like chat messages) that might follow the file data.</li>
     * <li><b>Auto-Directory:</b> Automatically creates parent directories if they do not exist.</li>
     * </ul>
     *
     * @param savePath   The full local system path (including filename) where the file will be saved.
     * @param in         The {@link DataInputStream} connected to the network socket.
     * @param size       The expected size of the file in bytes (must be sent in the header beforehand).
     * @param onProgress A callback accepting {@code (bytesRead, totalBytes)} to track progress.
     * @throws IOException If the stream ends prematurely (connection lost) or disk writing fails.
     */

    // UPDATED: Now accepts a Callback (readBytes, totalBytes)
    public static void receiveFile(String savePath, DataInputStream in, long size, BiConsumer<Long, Long> onProgress) throws IOException {
        File file = new File(savePath);
        if (file.getParentFile() != null) file.getParentFile().mkdirs();

        try (FileOutputStream fos = new FileOutputStream(savePath)) {
            byte[] buffer = new byte[1048576];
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