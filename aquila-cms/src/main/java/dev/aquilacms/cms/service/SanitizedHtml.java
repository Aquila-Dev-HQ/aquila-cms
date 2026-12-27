package dev.aquilacms.cms.service;

import java.util.Set;

/** Cleaned rich text plus the library media ids its images reference. */
public record SanitizedHtml(String html, Set<Long> mediaIds) {}
