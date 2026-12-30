package dev.aquilacms.cms.config;

import dev.aquilacms.cms.service.PayloadTooLargeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.util.unit.DataSize;

/**
 * Warns at startup when the host's Spring multipart limits would reject uploads the CMS would accept.
 * {@code @EventListener} on an {@code ApplicationReadyEvent} runs the method once the app has fully started.
 * The limits are read through {@code Binder}, which converts "10MB" strings to {@code DataSize} the same way Boot
 * does, without depending on Boot's multipart properties class.
 */
public class MultipartLimitCheck {

    private static final Logger log = LoggerFactory.getLogger(MultipartLimitCheck.class);

    private final AquilaCmsProperties props;
    private final Environment env;

    public MultipartLimitCheck(AquilaCmsProperties props, Environment env) {
        this.props = props;
        this.env = env;
    }

    /**
     * Compares Boot's two multipart limits with the CMS's upload limit and logs a warning for each one that is too low.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void check() {
        DataSize cms = props.media().maxUploadSize();
        // Only the Boot properties are read: a host-defined MultipartConfigElement or MultipartResolver bean is not
        // inspected. The request limit also counts multipart framing, so equal to the file limit is not enough.
        warnIfBelow("max-file-size", DataSize.ofMegabytes(1), cms, false);
        warnIfBelow("max-request-size", DataSize.ofMegabytes(10), cms, true);
    }

    /**
     * Warns when the host's limit is below the CMS's, or equal to it when {@code needsHeadroom} asks for more.
     * {@code bootDefault} is the limit that applies when the host has not set the property.
     */
    private void warnIfBelow(String name, DataSize bootDefault, DataSize cms,
            boolean needsHeadroom) {
        DataSize host = Binder.get(env).bind("spring.servlet.multipart." + name, DataSize.class).orElse(bootDefault);
        // A negative host value means "unlimited" in Boot.
        if (host.toBytes() >= 0 && needsHeadroom && host.compareTo(cms) == 0) {
            log.warn("Aquila CMS: spring.servlet.multipart.{} ({}) is not above aquila.cms.media.max-upload-size ({}); "
                    + "multipart framing counts toward the request limit, so uploads close to the limit will be "
                    + "rejected. Raise spring.servlet.multipart.max-request-size.", name,
                    PayloadTooLargeException.describe(host.toBytes()),
                    PayloadTooLargeException.describe(cms.toBytes()));
        } else if (host.toBytes() >= 0 && host.compareTo(cms) < 0) {
            String h = PayloadTooLargeException.describe(host.toBytes());
            log.warn("Aquila CMS: spring.servlet.multipart.{} ({}) is below aquila.cms.media.max-upload-size ({}); "
                    + "uploads above {} will be rejected. Raise spring.servlet.multipart.max-file-size and "
                    + "max-request-size.", name, h, PayloadTooLargeException.describe(cms.toBytes()), h);
        }
    }
}
