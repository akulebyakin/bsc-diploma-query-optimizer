/**
 * Largest page the contract allows (ADR 0021: `size` 1 to 200, default 50). The list pages filter, search and sort
 * on the client, so they ask for the largest page; paging in the interface comes with the real API (B12).
 */
export const MAX_PAGE_SIZE = 200;
