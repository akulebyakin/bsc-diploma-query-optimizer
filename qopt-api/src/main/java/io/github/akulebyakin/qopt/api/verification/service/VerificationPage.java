package io.github.akulebyakin.qopt.api.verification.service;

import java.util.List;

/** One page of the verification list and its position in the whole list. */
public record VerificationPage(List<VerificationListItem> items, int number, int size, long totalElements,
        int totalPages) {

    public VerificationPage {
        items = List.copyOf(items);
    }
}
