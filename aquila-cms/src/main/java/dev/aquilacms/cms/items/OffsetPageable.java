package dev.aquilacms.cms.items;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * A page that starts at any row offset. Spring's built-in {@code PageRequest} only knows page numbers (offset is
 * always a multiple of the page size), but the API takes {@code ?offset=3&limit=2} as given. Sorting is not carried
 * here: the {@code Specification} sets the order itself, because it also needs to join tables to sort.
 */
public class OffsetPageable implements Pageable {

    private final long offset;
    private final int limit;

    public OffsetPageable(long offset, int limit) {
        this.offset = offset;
        this.limit = limit;
    }

    // The page the offset falls in, rounded down: an offset need not be at the start of a page.
    @Override public int getPageNumber() { return (int) (offset / limit); }
    @Override public int getPageSize() { return limit; }
    @Override public long getOffset() { return offset; }
    @Override public Sort getSort() { return Sort.unsorted(); }
    @Override public Pageable next() { return new OffsetPageable(offset + limit, limit); }
    @Override public Pageable previousOrFirst() { return new OffsetPageable(Math.max(0, offset - limit), limit); }
    @Override public Pageable first() { return new OffsetPageable(0, limit); }
    @Override public Pageable withPage(int pageNumber) { return new OffsetPageable((long) pageNumber * limit, limit); }
    @Override public boolean hasPrevious() { return offset > 0; }
}
