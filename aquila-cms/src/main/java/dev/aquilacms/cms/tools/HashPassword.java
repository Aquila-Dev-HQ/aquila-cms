package dev.aquilacms.cms.tools;

import org.springframework.security.crypto.factory.PasswordEncoderFactories;

/** Command-line helper: prints a {bcrypt} hash to paste into aquila.cms.admin.password-hash. */
public final class HashPassword {

    private HashPassword() {}

    public static String hash(String raw) {
        // The delegating encoder defaults to bcrypt and prefixes the result with "{bcrypt}" so the format is self-describing.
        return PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(raw);
    }

    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("Usage: HashPassword <password>");
            System.exit(1);
        }
        System.out.println(hash(args[0]));
    }
}
