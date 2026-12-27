package dev.aquilacms.cms.items;

import java.util.Map;

/**
 * What a list request asks for, already split out of the HTTP query string: the admin list and the public API both
 * build one, so {@link ItemSearch} needs to know nothing about HTTP.
 *
 * @param q       the search box text ({@code null} or blank for none); ignored for {@link Audience#PUBLIC}
 * @param status  the status dropdown ({@code null} means {@link StatusFilter#ANY}); ignored for the public
 * @param filters field name to wanted value, equality only (the values are still text here)
 * @param sort    comma-separated keys, {@code -} prefix for descending ({@code null} for the default)
 * @param offset  rows to skip (not necessarily a multiple of {@code limit})
 * @param limit   rows to return; use {@link ItemSearch#defaultLimit} when the request gave none
 */
public record ItemQuery(String q, StatusFilter status, Map<String, String> filters, String sort, long offset,
        int limit) {}
