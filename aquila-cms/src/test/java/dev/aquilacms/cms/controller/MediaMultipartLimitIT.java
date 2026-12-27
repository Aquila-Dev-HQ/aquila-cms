package dev.aquilacms.cms.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.testhost.TestHostApplication;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * A real embedded server (MockMvc never enforces multipart limits). The host limit is 1KB, below the module's 10MB, so
 * the multipart parser rejects the upload before any controller is chosen.
 */
@SpringBootTest(classes = TestHostApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.servlet.multipart.max-file-size=1KB")
class MediaMultipartLimitIT {

    @LocalServerPort int port;

    private String token(CookieManager cm) {
        return cm.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("CMS-XSRF-TOKEN"))
                .findFirst().orElseThrow().getValue();
    }

    @Test
    void hostLimitBelowModuleLimitGivesProblem413() throws Exception {
        CookieManager cm = new CookieManager();
        HttpClient http = HttpClient.newBuilder().cookieHandler(cm).build();
        String base = "http://localhost:" + port;
        http.send(HttpRequest.newBuilder(URI.create(base + "/cms/api/admin/config")).build(),
                HttpResponse.BodyHandlers.ofString());
        http.send(HttpRequest.newBuilder(URI.create(base + "/cms/api/admin/login"))
                .header("X-CMS-XSRF-TOKEN", token(cm)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"username\":\"admin\",\"password\":\"secret\"}")).build(),
                HttpResponse.BodyHandlers.ofString());
        String boundary = "XXBOUNDARY";
        String body = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n%PDF" + "x".repeat(3000) + "\r\n--" + boundary + "--\r\n";
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(base + "/cms/api/admin/media"))
                .header("X-CMS-XSRF-TOKEN", token(cm))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(413);
        assertThat(r.headers().firstValue("content-type").orElse("")).startsWith("application/problem+json");
        assertThat(r.body()).contains("upload limit");
    }
}
