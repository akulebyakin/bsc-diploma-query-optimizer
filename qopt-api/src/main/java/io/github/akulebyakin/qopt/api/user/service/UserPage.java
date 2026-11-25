package io.github.akulebyakin.qopt.api.user.service;

import java.util.List;

/** One page of users with its position in the whole list (schemas {@code UserList} and {@code PageInfo}). */
public record UserPage(List<UserView> items, int number, int size, long totalElements, int totalPages) {

    public UserPage {
        items = List.copyOf(items);
    }
}
