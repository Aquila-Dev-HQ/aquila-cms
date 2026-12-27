package dev.aquilacms.cms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.example.testhost.TestHostApplication;
import dev.aquilacms.cms.config.AquilaCmsProperties;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.repository.CmsMediaAssetRepository;
import dev.aquilacms.cms.support.AdminSession;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(classes = TestHostApplication.class)
@AutoConfigureMockMvc
class MediaIT {

    static final String URL = "/cms/api/admin/media";

    @Autowired MockMvc mvc;
    @Autowired CmsMediaAssetRepository media;
    @Autowired dev.aquilacms.cms.items.ItemService items;
    @Autowired AquilaCmsProperties props;
    @Autowired dev.aquilacms.cms.storage.MediaStorage storage;

    final JsonMapper json = JsonMapper.builder().build();
    RequestPostProcessor admin;

    @BeforeEach
    void setUp() throws Exception {
        admin = AdminSession.login(mvc);
        clean();
    }

    @AfterEach
    void clean() {
        media.findAll().forEach(m -> storage.delete(m.getStoredPath())); // keep target/test-media from growing
        media.deleteAll();
    }

    static byte[] fixture(String name) throws IOException {
        try (InputStream in = MediaIT.class.getResourceAsStream("/media/" + name)) {
            return in.readAllBytes();
        }
    }

    MockHttpServletResponse upload(String fixture, String sentName, String sentType, String alt) throws Exception {
        var req = multipart(URL).file(new MockMultipartFile("file", sentName, sentType, fixture(fixture)));
        if (alt != null) {
            req.param("altText", alt);
        }
        return mvc.perform(req.with(admin)).andReturn().getResponse();
    }

    JsonNode uploadOk(String fixture, String sentName, String sentType) throws Exception {
        MockHttpServletResponse res = upload(fixture, sentName, sentType, null);
        assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(201);
        return json.readTree(res.getContentAsString());
    }

    @Test
    void uploadPngRecordsDimensions() throws Exception {
        MockHttpServletResponse res = upload("tiny.png", "my photo.png", "image/png", "A photo");
        assertThat(res.getStatus()).isEqualTo(201);
        JsonNode v = json.readTree(res.getContentAsString());
        assertThat(v.get("mimeType").asString()).isEqualTo("image/png");
        assertThat(v.get("width").asInt()).isEqualTo(3);
        assertThat(v.get("height").asInt()).isEqualTo(2);
        assertThat(v.get("altText").asString()).isEqualTo("A photo");
        assertThat(v.get("url").asString()).isEqualTo("/cms/media/" + v.get("id").asLong() + "/my-photo.png");
    }

    @Test
    void returnedUrlWorksEvenForFilenamesWithPercentAndSemicolon() throws Exception {
        // StrictHttpFirewall rejects "%25" and ";" in paths, so the URL's filename segment must be plain.
        for (String name : List.of("100%.png", "a;b c.png")) {
            JsonNode v = uploadOk("tiny.png", name, "image/png");
            mvc.perform(get(v.get("url").asString()))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
        }
    }

    @Test
    void webpDimensionsAreRead() throws Exception {
        JsonNode v = uploadOk("tiny.webp", "t.webp", "image/webp");
        assertThat(v.get("mimeType").asString()).isEqualTo("image/webp");
        assertThat(v.get("width").asInt()).isEqualTo(1);
    }

    @Test
    void pdfAndSvgHaveNoDimensions() throws Exception {
        JsonNode pdf = uploadOk("doc.pdf", "doc.pdf", "application/pdf");
        assertThat(pdf.get("width").isNull()).isTrue();
        JsonNode svg = uploadOk("evil.svg", "x.svg", "image/svg+xml");
        assertThat(svg.get("height").isNull()).isTrue();
    }

    @Test
    void clientContentTypeIsIgnored() throws Exception {
        // A PNG sent as "application/pdf" with a .pdf name is stored by what the bytes say.
        JsonNode v = uploadOk("tiny.png", "sneaky.pdf", "application/pdf");
        assertThat(v.get("mimeType").asString()).isEqualTo("image/png");
    }

    @Test
    void rejectsDisguisedFile() throws Exception {
        MockHttpServletResponse res = upload("fake.png", "fake.png", "image/png", null);
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(json.readTree(res.getContentAsString()).at("/errors/file").asString())
                .isEqualTo("unsupported file type");
        assertThat(media.count()).isZero();
    }

    @Test
    void listIsNewestFirstAndAltTextIsUpdatable() throws Exception {
        long first = uploadOk("tiny.png", "a.png", "image/png").get("id").asLong();
        long second = uploadOk("tiny.png", "b.png", "image/png").get("id").asLong();
        JsonNode list = json.readTree(mvc.perform(get(URL).with(admin)).andReturn().getResponse().getContentAsString());
        assertThat(list.get(0).get("id").asLong()).isEqualTo(second);
        assertThat(list.get(1).get("id").asLong()).isEqualTo(first);

        var res = mvc.perform(put(URL + "/" + first).with(admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"altText\":\"new alt\"}")).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(json.readTree(res.getContentAsString()).get("altText").asString()).isEqualTo("new alt");
    }

    @Test
    void altTextLimitIs500Characters() throws Exception {
        assertThat(upload("tiny.png", "a.png", "image/png", "a".repeat(500)).getStatus()).isEqualTo(201);
        MockHttpServletResponse res = upload("tiny.png", "a.png", "image/png", "a".repeat(501));
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(json.readTree(res.getContentAsString()).at("/errors/altText").isMissingNode()).isFalse();
    }

    @Test
    void filenameLosesFormatAndSeparatorCharsAndIsCutByCodePoints() throws Exception {
        long id = uploadOk("tiny.png", "a\u202Eb\u2028c\u2029d.png", "image/png").get("id").asLong();
        assertThat(media.findById(id).orElseThrow().getFilename()).isEqualTo("abcd.png");

        long id2 = uploadOk("tiny.png", "\uD83D\uDE00".repeat(300) + ".png", "image/png").get("id").asLong();
        String name = media.findById(id2).orElseThrow().getFilename();
        assertThat(name.length()).isLessThanOrEqualTo(255).isGreaterThan(250);
        assertThat(Character.isLowSurrogate(name.charAt(0))).isFalse();
        assertThat(name).endsWith(".png");
        assertThat(new String(name.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                java.nio.charset.StandardCharsets.UTF_8)).isEqualTo(name); // no lone surrogate was left behind
    }

    @Test
    void missingStoredFileIs404() throws Exception {
        long id = uploadOk("tiny.png", "a.png", "image/png").get("id").asLong();
        storage.delete(media.findById(id).orElseThrow().getStoredPath());
        assertThat(mvc.perform(get("/cms/media/" + id + "/a.png")).andReturn().getResponse().getStatus())
                .isEqualTo(404);
    }

    @Test
    void hugeDeclaredDimensionsAreRecordedWithoutDecoding() throws Exception {
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB),
                "png", out);
        byte[] png = out.toByteArray();
        java.nio.ByteBuffer.wrap(png).putInt(16, 100000).putInt(20, 100000); // IHDR width and height
        var crc = new java.util.zip.CRC32();
        crc.update(png, 12, 17); // chunk type + data
        java.nio.ByteBuffer.wrap(png).putInt(29, (int) crc.getValue());
        var req = multipart(URL).file(new MockMultipartFile("file", "big.png", "image/png", png));
        var res = mvc.perform(req.with(admin)).andReturn().getResponse();
        assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(201);
        JsonNode v = json.readTree(res.getContentAsString());
        assertThat(v.get("width").asInt()).isEqualTo(100000);
        assertThat(v.get("height").asInt()).isEqualTo(100000);
    }

    @Test
    void adminListShowsFilenameAndSize() throws Exception {
        uploadOk("tiny.png", "tiny.png", "image/png");
        JsonNode list = json.readTree(mvc.perform(get(URL).with(admin)).andReturn().getResponse().getContentAsString());
        assertThat(list.get(0).get("filename").asString()).isEqualTo("tiny.png");
        assertThat(list.get(0).get("sizeBytes").asLong()).isEqualTo(78);
    }

    @Test
    void publicEntryMediaHasNoFilename() throws Exception {
        long id = uploadOk("tiny.png", "tiny.png", "image/png").get("id").asLong();
        String title = "Public media " + java.util.UUID.randomUUID().toString().replace("-", "");
        long postId = items.create("test-post", new ItemRequest(null, Map.of("title", title, "cover", id)))
                .entity().getId();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/cms/api/admin/types/test-post/items/" + postId + "/publish").with(admin));

        String slug = json.readTree(mvc.perform(get("/cms/api/admin/types/test-post/items/" + postId).with(admin))
                .andReturn().getResponse().getContentAsString()).get("publication").get("slug").asString();
        JsonNode cover = json.readTree(mvc.perform(get("/cms/api/content/test-post/" + slug))
                .andReturn().getResponse().getContentAsString()).get("data").get("cover");
        assertThat(cover.get("url").asString()).isEqualTo("/cms/media/" + id + "/tiny.png");
        assertThat(cover.has("filename")).isFalse();
        assertThat(cover.has("sizeBytes")).isFalse();
    }

    @Test
    void adminEndpointsRequireLogin() throws Exception {
        assertThat(mvc.perform(get(URL)).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void servesWithHeaders() throws Exception {
        long id = uploadOk("tiny.png", "a.png", "image/png").get("id").asLong();
        MockHttpServletResponse res = mvc.perform(get("/cms/media/" + id + "/whatever.png")).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentType()).isEqualTo("image/png");
        assertThat(res.getHeader("Cache-Control")).isEqualTo("public, max-age=86400");
        assertThat(res.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(res.getHeader("Content-Security-Policy")).isNull();
        assertThat(res.getContentAsByteArray()).isEqualTo(fixture("tiny.png"));

        long svgId = uploadOk("evil.svg", "evil.svg", "image/svg+xml").get("id").asLong();
        MockHttpServletResponse svg = mvc.perform(get("/cms/media/" + svgId + "/evil.svg")).andReturn().getResponse();
        assertThat(svg.getStatus()).isEqualTo(200);
        assertThat(svg.getHeader("Content-Security-Policy")).isEqualTo("sandbox");
        assertThat(svg.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    void unknownIdIs404() throws Exception {
        assertThat(mvc.perform(get("/cms/media/999999/x.png")).andReturn().getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    void deleteBlockedWhileUsed() throws Exception {
        long id = uploadOk("tiny.png", "used.png", "image/png").get("id").asLong();
        String title = "Uses media " + java.util.UUID.randomUUID();
        long postId = items.create("test-post", new ItemRequest(null, Map.of("title", title, "cover", id)))
                .entity().getId();

        MockHttpServletResponse res = mvc.perform(delete(URL + "/" + id).with(admin)).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(409);
        assertThat(json.readTree(res.getContentAsString()).get("detail").asString())
                .isEqualTo("Can't delete used.png: 1 test post refers to it.");

        JsonNode usage = json.readTree(mvc.perform(get(URL + "/" + id + "/usage").with(admin)).andReturn()
                .getResponse().getContentAsString());
        assertThat(usage).hasSize(1);
        assertThat(usage.get(0).get("typeApiId").asString()).isEqualTo("test-post");
        assertThat(usage.get(0).get("itemId").asLong()).isEqualTo(postId);
        assertThat(usage.get(0).get("title").asString()).isEqualTo(title);
        assertThat(usage.get(0).get("via").asString()).isEqualTo("field");

        // Once the only user is gone the file can go too.
        items.trash("test-post", postId);
        items.delete("test-post", postId, true);
        assertThat(mvc.perform(delete(URL + "/" + id).with(admin)).andReturn().getResponse().getStatus())
                .isEqualTo(204);
    }

    /** The module's own limit, set tiny, must give a 413 problem (not a 500 or HTML). */
    @Nested
    @TestPropertySource(properties = "aquila.cms.media.max-upload-size=1KB")
    class Oversize {
        @Test
        void oversizeIs413Problem() throws Exception {
            MockHttpServletResponse res = upload("doc.pdf", "doc.pdf", "application/pdf", null);
            assertThat(res.getStatus()).isEqualTo(413);
            assertThat(res.getContentType()).startsWith("application/problem+json");
            assertThat(json.readTree(res.getContentAsString()).get("detail").asString()).contains("upload limit");
            assertThat(media.count()).isZero();
        }
    }
}
