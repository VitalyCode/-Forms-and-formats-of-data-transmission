import org.apache.http.NameValuePair;
import org.apache.http.client.ServiceUnavailableRetryStrategy;
import org.apache.http.client.utils.URIBuilder;
import org.apache.http.client.utils.URLEncodedUtils;

import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Server {

    private final int port;

    private final ExecutorService threadPool = Executors.newFixedThreadPool(64);

    private final List<String> validPaths = List.of("/index.html", "/spring.svg", "/spring.png", "/resources.html", "/styles.css", "/app.js", "/links.html", "/forms.html", "/classic.html", "/events.html", "/events.js");

    private final Map<String, Handler> handlers = new HashMap<>();

    public Server(int port) {

        this.port = port;
    }

    public void start() {

        try (ServerSocket serverSocket = new ServerSocket(port)) {

            System.out.println("Сервер запущен на порту: " + port);

            while (true) {

                Socket socket = serverSocket.accept();

                System.out.println("Подключен новый клиент: " + socket.getInetAddress());

                threadPool.submit(() -> handleConnection(socket));
            }
        }
        catch (Exception e) {

            throw new RuntimeException(e);
        }
    }

    public void handleConnection(Socket socket) {

        try (

                BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream()));

                BufferedOutputStream output = new BufferedOutputStream(socket.getOutputStream())
        ) {

            String requestLine = input.readLine();

            if (requestLine == null) {

                return;
            }

            String[] parts = requestLine.split(" ");
            if (parts.length != 3) {

                badRequest(output, validPaths, parts);

                return;
            }

            // Данные запроса
            String method = parts[0];
            String rawUri = parts[1];
            String protocol = parts[2];

            System.out.println("Метод: "+method);
            System.out.println("Запрос: "+rawUri);
            System.out.println("Протокол: "+protocol);

            // Разбираем URI на путь и параметры

            URI uri;

            try {

                uri = new URI(rawUri);

            }
            catch (URISyntaxException e) {

                badRequest(output, validPaths, parts);

                return;
            }

            String path = uri.getPath();

            List<NameValuePair> queryParamsList = URLEncodedUtils.parse(uri, "UTF-8");

            Map<String, String> queryParams = getQueryParams(queryParamsList);

            if (!validPaths.contains(path)) {

                notFound(output, path);

                return;
            }

            Handler handler = handlers.get(path);

            if (handler != null) {

                handler.handle(requestLine, output, queryParams);

                return;
            }

            // Обработка файлов - кроме /classic.html....

            // путь файла: String path = uri.getPath() -> uri = new URI(rawUri) ->  String rawUri = parts[1];
            final var filePath = Path.of(".", "public", path);

            // тип файла
            final var typeFile = Files.probeContentType(filePath);

            if ("/classic.html".equals(path)) {

                // Обрабатываем classic.html

                final var template = Files.readString(filePath);

                // html код - страницы
                System.out.println(template);

                final var content = template
                        .replace("{time}", LocalDateTime.now().toString())
                        .replace("{parameters}", renderQueryParams(queryParams))
                        .getBytes();

                output.write((
                                "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: " + typeFile + "\r\n" +
                                "Content-Length: " + content.length + "\r\n" +
                                "Connection: close\r\n" +
                                "\r\n"
                ).getBytes());
                output.write(content);
                output.flush();
            } else {

                // копирую файлы для отправки!!!
                final var length = Files.size(filePath); // длина файла

                output.write((
                        "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: " + typeFile + "\r\n" +
                                "Content-Length: " + length + "\r\n" +
                                "Connection: close\r\n" +
                                "\r\n"
                ).getBytes());
                Files.copy(filePath, output);
                output.flush();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void notFound(BufferedOutputStream out, String path) throws IOException {
        out.write((
                "HTTP/1.1 404 Not Found\r\n" +
                        "Content-Length: 0\r\n" +
                        "Connection: close\r\n" +
                        "\r\n"
        ).getBytes());
        out.flush();
    }

    public void badRequest(BufferedOutputStream out, List<String> paths, String[] parts) throws IOException {
        out.write((
                "HTTP/1.1 400 Bad Request\r\n" +
                        "Content-Length: 0\r\n" +
                        "Connection: close\r\n" +
                        "\r\n"
        ).getBytes());
        out.flush();
    }

    public Map<String, String> getQueryParams(List<NameValuePair> pairs) {

        Map<String, String> map = new HashMap<>();

        for (NameValuePair pair : pairs) {

            map.put(pair.getName(), pair.getValue());
        }
        return map;
    }

    public String renderQueryParams(Map<String, String> queryParams) {

        if (queryParams.isEmpty()) {

            return "(no)";
        }

        StringBuilder sb = new StringBuilder();

        for (var entry : queryParams.entrySet()) {

            sb.append(entry.getKey()).append("=").append(entry.getValue()).append(", ");
        }

        return sb.substring(0, Math.max(0, sb.length() - 2)); // Удаляем последнюю запятую и пробел....................................
    }

    // Интерфейс обработчика запросов
    public interface Handler {

        void handle(String requestLine, BufferedOutputStream out, Map<String, String> queryParams) throws IOException;
    }
}


