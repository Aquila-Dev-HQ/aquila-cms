package dev.aquilacms.cms.items;

import java.util.List;

/** One page of a search: the items, and how many match in total (ignoring the paging). */
public record ItemPage(List<LoadedItem> items, long total) {}
