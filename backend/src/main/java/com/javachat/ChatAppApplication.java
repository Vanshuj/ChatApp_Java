package com.javachat;

import org.glassfish.tyrus.server.Server;
import com.javachat.websocket.ChatWebSocket;

import java.io.*;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

public class ChatAppApplication {
    public static void main(String[] args) {
        // Extract static resources from the classpath/JAR to a temp directory
        File tempStaticDir = extractStaticResources();

        // Configure Tyrus server properties
        Map<String, Object> properties = new HashMap<>();
        properties.put(Server.STATIC_CONTENT_ROOT, tempStaticDir.getAbsolutePath());

        // Read port from environment variable (required for Render deployment), fallback to 8080
        int port = 8080;
        String portEnv = System.getenv("PORT");
        if (portEnv != null && !portEnv.trim().isEmpty()) {
            try {
                port = Integer.parseInt(portEnv.trim());
            } catch (NumberFormatException e) {
                System.err.println("Invalid PORT environment variable value: " + portEnv + ". Using default port 8080.");
            }
        }

        // Initialize standalone Tyrus server on dynamic port
        Server server = new Server("0.0.0.0", port, "", properties, ChatWebSocket.class);

        try {
            server.start();

            System.out.println("==================================================");
            System.out.println("Java Chat Standalone Server Started!");
            System.out.println("WebSocket endpoint: ws://localhost:" + port + "/chat/{username}");
            System.out.println("Web client: http://localhost:" + port + "/index.html");
            System.out.println("Press Enter to stop the server...");
            System.out.println("==================================================");

            // Keep the main thread alive. Wait for input if interactive console is available.
            // If running headless (like on Render/Docker), use a sleep loop to keep the process running.
            if (System.console() != null) {
                System.out.println("Press Enter to stop the server...");
                new BufferedReader(new InputStreamReader(System.in)).readLine();
            } else {
                System.out.println("Running in non-interactive environment. Press Ctrl+C to stop.");
                while (!Thread.currentThread().isInterrupted()) {
                    try {
                        Thread.sleep(10000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            server.stop();
            System.out.println("Server stopped.");
        }
    }

    private static File extractStaticResources() {
        try {
            // Create a temp directory for serving web static files
            File tempDir = Files.createTempDirectory("chat-static-").toFile();
            tempDir.deleteOnExit();

            // List of resources to extract
            String[] resourcePaths = {
                "static/index.html",
                "static/css/style.css",
                "static/js/api.js",
                "static/js/app.js"
            };

            for (String path : resourcePaths) {
                try (InputStream is = ChatAppApplication.class.getClassLoader().getResourceAsStream(path)) {
                    if (is != null) {
                        // Resolve local output file path inside temp directory
                        String relativePath = path.substring("static/".length());
                        File outFile = new File(tempDir, relativePath);
                        
                        // Create directories if they do not exist
                        outFile.getParentFile().mkdirs();
                        outFile.deleteOnExit();

                        // Write resource content
                        try (OutputStream os = new FileOutputStream(outFile)) {
                            byte[] buffer = new byte[4096];
                            int bytesRead;
                            while ((bytesRead = is.read(buffer)) != -1) {
                                os.write(buffer, 0, bytesRead);
                            }
                        }
                    } else {
                        System.err.println("Static resource not found in classpath: " + path);
                    }
                }
            }
            return tempDir;
        } catch (IOException e) {
            throw new RuntimeException("Failed to extract static resources for serving", e);
        }
    }
}
