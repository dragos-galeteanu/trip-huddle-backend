package com.triphuddle.common.picture;

import org.junit.jupiter.api.Test;

import java.nio.ByteOrder;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The orientation is read from either byte order, and anything unreadable counts as upright.
 */
class ExifOrientationTest {

    @Test
    void readsTheOrientationInEitherByteOrder() {
        assertThat(ExifOrientation.of(Pictures.phoneJpeg(10, 10, 6, ByteOrder.BIG_ENDIAN))).isEqualTo(6);
        assertThat(ExifOrientation.of(Pictures.phoneJpeg(10, 10, 8, ByteOrder.LITTLE_ENDIAN))).isEqualTo(8);
    }

    @Test
    void anythingWithoutAReadableOrientationIsUpright() {
        assertThat(ExifOrientation.of(new byte[0])).isOne();
        assertThat(ExifOrientation.of(Pictures.image("png", 4, 4))).as("not a JPEG").isOne();
        assertThat(ExifOrientation.of(Pictures.image("jpg", 4, 4))).as("no EXIF").isOne();
        assertThat(ExifOrientation.of(Pictures.phoneJpeg(10, 10, 0, ByteOrder.BIG_ENDIAN))).as("out of range")
                .isOne();

        byte[] badOrder = Pictures.phoneJpeg(10, 10, 6, ByteOrder.BIG_ENDIAN);
        badOrder[12] = 'X';
        assertThat(ExifOrientation.of(badOrder)).isOne();

        byte[] farDirectory = Pictures.phoneJpeg(10, 10, 6, ByteOrder.BIG_ENDIAN);
        farDirectory[16] = 0x7F;
        assertThat(ExifOrientation.of(farDirectory)).isOne();

        byte[] manyEntries = Pictures.phoneJpeg(10, 10, 6, ByteOrder.BIG_ENDIAN);
        manyEntries[20] = 0x7F;
        manyEntries[22] = 0;
        manyEntries[23] = 1;
        assertThat(ExifOrientation.of(manyEntries)).isOne();

        byte[] noOrientation = Pictures.phoneJpeg(10, 10, 6, ByteOrder.BIG_ENDIAN);
        // The orientation's tag, 0x0112, becomes 0x0113.
        noOrientation[23] = 0x13;
        assertThat(ExifOrientation.of(noOrientation)).isOne();

        byte[] truncated = Arrays.copyOf(Pictures.phoneJpeg(10, 10, 6, ByteOrder.BIG_ENDIAN), 12);
        assertThat(ExifOrientation.of(truncated)).isOne();
        assertThat(ExifOrientation.of(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9})).isOne();
    }
}
