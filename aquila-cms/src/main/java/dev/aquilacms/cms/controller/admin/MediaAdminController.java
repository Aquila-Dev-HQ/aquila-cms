package dev.aquilacms.cms.controller.admin;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.aquilacms.cms.config.AquilaCmsProperties;
import dev.aquilacms.cms.controller.dto.AdminMediaView;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.service.MediaService;
import dev.aquilacms.cms.service.MediaService.MediaUsage;
import dev.aquilacms.cms.service.MediaUrls;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Admin media library API. Login and CSRF are enforced earlier by the security filter chain. */
@RestController
@RequestMapping("/cms/api/admin/media")
public class MediaAdminController {

    /** The JSON body of an alt text change. */
    public record AltTextRequest(@JsonProperty("altText") String altText) {}

    private final MediaService service;
    private final AquilaCmsProperties props;

    public MediaAdminController(MediaService service, AquilaCmsProperties props) {
        this.service = service;
        this.props = props;
    }

    /** GET: every file in the library, newest first. */
    @GetMapping
    public List<AdminMediaView> list() {
        return service.list().stream().map(this::view).toList();
    }

    // Spring binds a multipart form field named "file" to a MultipartFile, its wrapper for one upload; altText is
    // an ordinary form field. required = false so a missing file reaches the service and becomes a clean 400.
    /**
     * POST: stores one uploaded file and answers 201 with it. 400 when the file is missing or of an unsupported type,
     * 413 when it is above the upload limit.
     */
    @PostMapping(consumes = "multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminMediaView upload(@RequestParam(name = "file", required = false) MultipartFile file,
            @RequestParam(name = "altText", required = false) String altText) {
        return view(service.upload(file, altText));
    }

    /** PUT /{id}: changes the file's alt text. */
    @PutMapping("/{id}")
    public AdminMediaView updateAltText(@PathVariable long id, @RequestBody AltTextRequest body) {
        return view(service.updateAltText(id, body.altText()));
    }

    /** GET /{id}/usage: every place that uses the file. */
    @GetMapping("/{id}/usage")
    public List<MediaUsage> usage(@PathVariable long id) {
        return service.usage(id);
    }

    /** DELETE /{id}: deletes the file. Answers 204, or 409 while anything still uses it. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        service.delete(id);
    }

    /** The asset as the admin API shows it, with its public URL worked out. */
    private AdminMediaView view(MediaAsset a) {
        return new AdminMediaView(a.getId(), MediaUrls.url(props.publicBaseUrl(), a.getId(), a.getFilename()),
                a.getAltText(), a.getWidth(), a.getHeight(), a.getMimeType(), a.getFilename(), a.getSizeBytes());
    }
}
