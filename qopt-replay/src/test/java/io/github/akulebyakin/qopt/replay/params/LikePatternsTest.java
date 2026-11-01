package io.github.akulebyakin.qopt.replay.params;

import io.github.akulebyakin.qopt.protocol.LengthBucket;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LikePatternsTest {

    @Test
    void prefixLengthIsClampedIntoTheShapeBucket() {
        assertThat(LikePatterns.prefixLength(3, LengthBucket.UP_TO_8)).isEqualTo(3);
        assertThat(LikePatterns.prefixLength(12, LengthBucket.UP_TO_8)).isEqualTo(7);
        assertThat(LikePatterns.prefixLength(3, LengthBucket.UP_TO_32)).isEqualTo(8);
        assertThat(LikePatterns.prefixLength(3, LengthBucket.UP_TO_255)).isEqualTo(32);
        assertThat(LikePatterns.prefixLength(3, LengthBucket.LONGER)).isEqualTo(255);
        assertThat(LikePatterns.prefixLength(3, LengthBucket.NOT_APPLICABLE)).isEqualTo(3);
        assertThat(LikePatterns.prefixLength(3, LengthBucket.EMPTY)).isZero();
    }

    @Test
    void prefixPatternEscapesWildcardsAndHandlesShortValues() {
        assertThat(LikePatterns.prefixPattern("Abcdef", 3)).isEqualTo("Abc%");
        assertThat(LikePatterns.prefixPattern("Ab", 3)).isEqualTo("Ab%");
        assertThat(LikePatterns.prefixPattern("a_%\\x", 4)).isEqualTo("a\\_\\%\\\\%");
        assertThat(LikePatterns.prefixPattern("Abc", 0)).isEqualTo("%");
        assertThat(LikePatterns.prefixPattern("😀bc", 1)).isEqualTo("😀%");
    }
}
