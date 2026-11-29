package forge.web;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * The page itself, with its script and stylesheet addressed by a version taken from their contents
 * ({@code app.js?v=...}). A phone that kept an old copy of either (browsers keep files the server says
 * nothing about for hours) gets the new one as soon as the page loads after a deploy.
 */
final class IndexServlet extends HttpServlet {
    private final byte[] page;

    IndexServlet() throws IOException {
        String html = read("/web/index.html");
        String js = read("/web/app.js"), css = read("/web/app.css");
        page = html.replace("src=\"app.js\"", "src=\"app.js?v=" + version(js) + "\"")
                .replace("href=\"app.css\"", "href=\"app.css?v=" + version(css) + "\"")
                .getBytes(StandardCharsets.UTF_8);
    }

    private static String read(String resource) throws IOException {
        try (InputStream in = IndexServlet.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("missing " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String version(String content) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d, 0, 6);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setContentType("text/html");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-cache"); // always ask: the page names the current script
        resp.getOutputStream().write(page);
    }
}
