package com.triphuddle.common.picture;

/**
 * Reads the orientation a camera wrote into a JPEG's EXIF block, which says how to turn the pixels to show them
 * upright. Everything else in the block is ignored, and none of it is kept.
 */
final class ExifOrientation {

    private static final int ORIENTATION_TAG = 0x0112;

    private ExifOrientation() {
    }

    /**
     * Find the EXIF orientation of a picture.
     *
     * @param picture the file
     * @return 1 to 8, or 1 (upright) for anything without a readable one
     */
    static int of(byte[] picture) {
        if (picture.length < 4 || u8(picture, 0) != 0xFF || u8(picture, 1) != 0xD8) {
            return 1;
        }
        int at = 2;
        // Walks the JPEG's segments up to the image data, looking for the APP1 segment that holds EXIF.
        while (at + 4 <= picture.length && u8(picture, at) == 0xFF) {
            int marker = u8(picture, at + 1);
            if (marker == 0xDA || marker == 0xD9) {
                return 1;
            }
            int length = (u8(picture, at + 2) << 8) | u8(picture, at + 3);
            int end = at + 2 + length;
            if (marker == 0xE1 && length >= 16 && end <= picture.length && isExifHeader(picture, at + 4)) {
                return fromTiff(picture, at + 10, end);
            }
            at = end;
        }
        return 1;
    }

    private static boolean isExifHeader(byte[] bytes, int at) {
        return bytes[at] == 'E' && bytes[at + 1] == 'x' && bytes[at + 2] == 'i' && bytes[at + 3] == 'f'
                && bytes[at + 4] == 0 && bytes[at + 5] == 0;
    }

    private static int fromTiff(byte[] bytes, int start, int end) {
        boolean isLittleEndian = bytes[start] == 'I' && bytes[start + 1] == 'I';
        if (!isLittleEndian && !(bytes[start] == 'M' && bytes[start + 1] == 'M')) {
            return 1;
        }
        long directory = start + read(bytes, start + 4, 4, isLittleEndian);
        if (directory + 2 > end) {
            return 1;
        }
        int entries = (int) read(bytes, (int) directory, 2, isLittleEndian);
        for (int entry = 0; entry < entries; entry++) {
            long at = directory + 2 + entry * 12L;
            if (at + 12 > end) {
                return 1;
            }
            if (read(bytes, (int) at, 2, isLittleEndian) == ORIENTATION_TAG) {
                long value = read(bytes, (int) at + 8, 2, isLittleEndian);
                return value >= 1 && value <= 8 ? (int) value : 1;
            }
        }
        return 1;
    }

    private static long read(byte[] bytes, int at, int length, boolean isLittleEndian) {
        long value = 0;
        for (int i = 0; i < length; i++) {
            int shift = isLittleEndian ? 8 * i : 8 * (length - 1 - i);
            value |= (long) u8(bytes, at + i) << shift;
        }
        return value;
    }

    private static int u8(byte[] bytes, int at) {
        return bytes[at] & 0xFF;
    }
}
