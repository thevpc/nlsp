package net.thevpc.nlsp.host;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandshakeIntegrationTest {

    private static final String PLUGIN_ID = "net.thevpc.nlsp:lsp-dummy-plugin#1.0.0.0";

    @TempDir
    Path tempHome;

    @Test
    void handshakeLoadsPluginThroughNutsWithColdCacheAndCleanStdout() throws Exception {
        Path dummyClasses = Path.of(System.getProperty("nlsp.test.dummy-classes"));
        assertTrue(Files.isDirectory(dummyClasses), "dummy plugin classes not found: " + dummyClasses);

        Path artifactDir = tempHome.resolve(".m2/repository/net/thevpc/nlsp/lsp-dummy-plugin/1.0.0.0");
        Files.createDirectories(artifactDir);
        zipDirectory(dummyClasses, artifactDir.resolve("lsp-dummy-plugin-1.0.0.0.jar"));
        Files.writeString(artifactDir.resolve("lsp-dummy-plugin-1.0.0.0.pom"), """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>net.thevpc.nlsp</groupId>
                  <artifactId>lsp-dummy-plugin</artifactId>
                  <version>1.0.0.0</version>
                  <packaging>jar</packaging>
                </project>
                """, StandardCharsets.UTF_8);

        Path config = tempHome.resolve("plugins.tson");
        Files.writeString(config, """
                builtinDefaults: false
                plugins: [
                  { id: "%s" }
                ]
                """.formatted(PLUGIN_ID), StandardCharsets.UTF_8);

        HostProcess host = startHost(config);
        try {
            JsonObject initialize = host.request(1, "initialize", Map.of("capabilities", Map.of()));
            JsonObject initResult = initialize.getAsJsonObject("result");
            assertNotNull(initResult, "initialize result missing: " + initialize);
            JsonObject capabilities = initResult.getAsJsonObject("capabilities");
            assertNotNull(capabilities);
            assertEquals(true, capabilities.get("hoverProvider").getAsBoolean());
            assertEquals(true, capabilities.get("colorProvider").getAsBoolean());
            assertFalse(capabilities.has("completionProvider"), "unexpected completion capability");
            assertEquals("nlsp", initResult.getAsJsonObject("serverInfo").get("name").getAsString());

            host.notify("initialized", Map.of());
            host.notify("textDocument/didOpen", Map.of(
                    "textDocument", Map.of(
                            "uri", "file:///tmp/sample.dummy",
                            "languageId", "dummy",
                            "version", 1,
                            "text", "hello"
                    )
            ));

            JsonObject hoverResponse = host.request(2, "textDocument/hover", Map.of(
                    "textDocument", Map.of("uri", "file:///tmp/sample.dummy"),
                    "position", Map.of("line", 0, "character", 0)
            ));
            JsonObject hoverResult = hoverResponse.getAsJsonObject("result");
            assertNotNull(hoverResult, "hover result missing: " + hoverResponse);
            assertEquals("Dummy hover response",
                    hoverResult.getAsJsonObject("contents").get("value").getAsString());

            JsonObject colorsResponse = host.request(3, "textDocument/documentColor", Map.of(
                    "textDocument", Map.of("uri", "file:///tmp/sample.dummy")
            ));
            JsonObject colorResult = colorsResponse.getAsJsonArray("result").get(0).getAsJsonObject();
            assertEquals(1.0, colorResult.getAsJsonObject("color").get("red").getAsDouble());
            assertEquals(0.0, colorResult.getAsJsonObject("color").get("blue").getAsDouble());

            JsonObject presentationResponse = host.request(4, "textDocument/colorPresentation", Map.of(
                    "textDocument", Map.of("uri", "file:///tmp/sample.dummy"),
                    "range", Map.of(
                            "start", Map.of("line", 0, "character", 0),
                            "end", Map.of("line", 0, "character", 1)),
                    "color", Map.of("red", 1.0, "green", 0.0, "blue", 0.0, "alpha", 1.0)
            ));
            JsonObject presentation = presentationResponse.getAsJsonArray("result").get(0).getAsJsonObject();
            assertEquals("dummy-red", presentation.get("label").getAsString());
            assertEquals("r", presentation.getAsJsonObject("textEdit").get("newText").getAsString());

            JsonObject shutdownResponse = host.request(5, "shutdown", null);
            assertTrue(shutdownResponse.has("result"));
            assertTrue(shutdownResponse.get("result").isJsonNull());

            host.notify("exit", null);
            host.closeInput();
            assertTrue(host.process.waitFor(20, TimeUnit.SECONDS), "host did not exit");
            assertEquals(0, host.process.exitValue());

            String stdout = host.finishStdout();
            assertOnlyProtocolFrames(stdout);
            assertFalse(stdout.contains("[nlsp]"), "logs leaked into stdout: " + stdout);
            assertFalse(stdout.contains("Network Updatable Things"), "Nuts banner leaked into stdout");
        } finally {
            host.destroy();
        }

        String stderr = new String(host.process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(stderr.contains("loaded plugin " + PLUGIN_ID),
                "plugin load log missing from stderr: " + stderr);
    }

    @Test
    void missingPluginIsLoggedAndServerStillStartsWithNoCapabilities() throws Exception {
        Path config = tempHome.resolve("broken-plugins.tson");
        Files.writeString(config, """
                builtinDefaults: false
                plugins: [
                  "net.thevpc.nlsp:does-not-exist#9.9.9"
                ]
                """, StandardCharsets.UTF_8);

        HostProcess host = startHost(config);
        try {
            JsonObject response = host.request(1, "initialize", Map.of("capabilities", Map.of()));
            JsonObject capabilities = response.getAsJsonObject("result").getAsJsonObject("capabilities");
            assertNotNull(capabilities.get("textDocumentSync"));
            assertFalse(capabilities.has("hoverProvider"));
            host.request(2, "shutdown", null);
            host.notify("exit", null);
            host.closeInput();
            assertTrue(host.process.waitFor(20, TimeUnit.SECONDS), "host did not exit");
        } finally {
            host.destroy();
        }
        String stderr = new String(host.process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(stderr.contains("failed to load plugin net.thevpc.nlsp:does-not-exist#9.9.9"),
                "missing plugin failure log missing from stderr: " + stderr);
    }

    private HostProcess startHost(Path config) throws IOException {
        String classpath = System.getProperty("surefire.test.class.path",
                System.getProperty("java.class.path"));
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Process process = new ProcessBuilder(
                java.toString(),
                "-Duser.home=" + tempHome,
                "-cp", classpath,
                Main.class.getName(),
                "--offline",
                "--config=" + config
        ).start();
        return new HostProcess(process);
    }

    private static void zipDirectory(Path root, Path targetJar) throws IOException {
        root = root.toAbsolutePath().normalize();
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(targetJar))) {
            try (var stream = Files.walk(root)) {
                for (Path file : stream.filter(Files::isRegularFile).sorted().toList()) {
                    String entryName = root.relativize(file).toString().replace('\\', '/');
                    jar.putNextEntry(new JarEntry(entryName));
                    Files.copy(file, jar);
                    jar.closeEntry();
                }
            }
        }
    }

    private static void assertOnlyProtocolFrames(String stdout) {
        int index = 0;
        int frames = 0;
        while (index < stdout.length()) {
            int headerEnd = stdout.indexOf("\r\n\r\n", index);
            assertTrue(headerEnd > index, "non-protocol bytes on stdout at " + index + ": "
                    + stdout.substring(index, Math.min(stdout.length(), index + 120)));
            String headers = stdout.substring(index, headerEnd);
            assertTrue(headers.startsWith("Content-Length:"),
                    "unexpected header block on stdout: " + headers);
            int contentLength = -1;
            for (String headerLine : headers.split("\r\n")) {
                if (headerLine.toLowerCase().startsWith("content-length:")) {
                    contentLength = Integer.parseInt(headerLine.substring("content-length:".length()).trim());
                }
            }
            assertTrue(contentLength >= 0, "missing Content-Length in: " + headers);
            int bodyStart = headerEnd + 4;
            int next = bodyStart + contentLength;
            assertTrue(next <= stdout.length(), "truncated protocol body");
            String body = stdout.substring(bodyStart, next);
            assertTrue(body.startsWith("{"), "protocol body is not JSON: " + body);
            index = next;
            frames++;
        }
        assertTrue(frames >= 4, "expected at least 4 protocol frames, got " + frames);
    }

    private static final class HostProcess {
        final Process process;
        final Gson gson = new Gson();
        final ByteArrayOutputStream capture = new ByteArrayOutputStream();
        final OutputStream out;
        final InputStream in;

        HostProcess(Process process) {
            this.process = process;
            this.out = process.getOutputStream();
            this.in = process.getInputStream();
        }

        JsonObject request(int id, String method, Object params) throws IOException {
            JsonObject request = new JsonObject();
            request.addProperty("jsonrpc", "2.0");
            request.addProperty("id", id);
            request.addProperty("method", method);
            if (params != null) {
                request.add("params", gson.toJsonTree(params));
            }
            send(gson.toJson(request));
            return readResponse(id);
        }

        void notify(String method, Object params) throws IOException {
            JsonObject notification = new JsonObject();
            notification.addProperty("jsonrpc", "2.0");
            notification.addProperty("method", method);
            if (params != null) {
                notification.add("params", gson.toJsonTree(params));
            }
            send(gson.toJson(notification));
        }

        private void send(String json) throws IOException {
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            String header = "Content-Length: " + body.length + "\r\n\r\n";
            out.write(header.getBytes(StandardCharsets.US_ASCII));
            out.write(body);
            out.flush();
        }

        private JsonObject readResponse(int id) throws IOException {
            while (true) {
                String line;
                int contentLength = -1;
                while ((line = readLine()) != null && !line.isEmpty()) {
                    if (line.toLowerCase().startsWith("content-length:")) {
                        contentLength = Integer.parseInt(line.substring("content-length:".length()).trim());
                    }
                }
                if (contentLength < 0) {
                    throw new IOException("missing Content-Length header");
                }
                byte[] body = readExact(contentLength);
                JsonObject message = gson.fromJson(new String(body, StandardCharsets.UTF_8), JsonObject.class);
                if (message.has("id") && !message.get("id").isJsonNull()
                        && message.get("id").getAsInt() == id) {
                    return message;
                }
                // notifications such as textDocument/publishDiagnostics are skipped
            }
        }

        private String readLine() throws IOException {
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            while (true) {
                int c = in.read();
                if (c < 0) {
                    if (line.size() == 0) {
                        return null;
                    }
                    throw new EOFException("unexpected EOF reading header line");
                }
                capture.write(c);
                if (c == '\n') {
                    byte[] bytes = line.toByteArray();
                    int len = bytes.length;
                    if (len > 0 && bytes[len - 1] == '\r') {
                        len--;
                    }
                    return new String(bytes, 0, len, StandardCharsets.US_ASCII);
                }
                line.write(c);
            }
        }

        private byte[] readExact(int length) throws IOException {
            byte[] body = new byte[length];
            int offset = 0;
            while (offset < length) {
                int read = in.read(body, offset, length - offset);
                if (read < 0) {
                    throw new EOFException("unexpected EOF reading body");
                }
                capture.write(body, offset, read);
                offset += read;
            }
            return body;
        }

        void closeInput() throws IOException {
            out.close();
        }

        String finishStdout() throws IOException {
            capture.write(in.readAllBytes());
            return capture.toString(StandardCharsets.UTF_8);
        }

        void destroy() {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }
}
