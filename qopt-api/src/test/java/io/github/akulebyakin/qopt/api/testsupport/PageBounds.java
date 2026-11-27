package io.github.akulebyakin.qopt.api.testsupport;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.function.Supplier;

import io.github.akulebyakin.qopt.api.PageInfo;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Bound of the {@code page} parameter shared by every paged list: a page whose offset {@code page * size} would not
 * fit into an {@code int} is a field error (422 {@code OUT_OF_RANGE}), not an overflow answered with 500; the largest
 * allowed page with the largest size still answers 200 with no items.
 */
public final class PageBounds {

    private PageBounds() {
    }

    /** Runs the overflow and boundary cases against fresh copies of {@code list} (a signed-in list request). */
    public static void assertPageIsBounded(MockMvc mvc, Supplier<MockHttpServletRequestBuilder> list)
            throws Exception {
        String[][] tooLarge = {
            {String.valueOf(Integer.MAX_VALUE), String.valueOf(PageInfo.MAX_SIZE)},
            {String.valueOf(PageInfo.MAX_PAGE + 1), "1"},
        };
        for (String[] pageAndSize : tooLarge) {
            mvc.perform(list.get().param("page", pageAndSize[0]).param("size", pageAndSize[1]))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("page"))
                    .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"));
        }
        mvc.perform(list.get().param("page", String.valueOf(PageInfo.MAX_PAGE))
                        .param("size", String.valueOf(PageInfo.MAX_SIZE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.page.number").value(PageInfo.MAX_PAGE));
    }
}
