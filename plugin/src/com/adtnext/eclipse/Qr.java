package com.adtnext.eclipse;

import java.nio.charset.StandardCharsets;

/** QR kecil tanpa library: versi 4 (33x33), koreksi M, mode byte, maksimal 62 byte. */
final class Qr {
    static final int SIZE = 33;
    private final boolean[][] dark = new boolean[SIZE][SIZE];
    private final boolean[][] fixed = new boolean[SIZE][SIZE];

    static boolean[][] encode(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 62) {
            throw new IllegalArgumentException("Teks terlalu panjang untuk QR");
        }
        Qr qr = new Qr();
        qr.patterns();
        qr.place(codewords(bytes));
        return qr.dark;
    }

    /** 2 blok @ 32 byte data + 18 byte koreksi, disisipkan bergantian. */
    private static byte[] codewords(byte[] bytes) {
        StringBuilder bits = new StringBuilder("0100");
        append(bits, bytes.length, 8);
        for (byte b : bytes) {
            append(bits, b & 0xFF, 8);
        }
        bits.append("0000", 0, Math.min(4, 512 - bits.length()));
        while (bits.length() % 8 != 0) {
            bits.append('0');
        }
        for (int pad = 0xEC; bits.length() < 512; pad ^= 0xEC ^ 0x11) {
            append(bits, pad, 8);
        }
        byte[] data = new byte[64];
        for (int i = 0; i < 64; i++) {
            data[i] = (byte) Integer.parseInt(bits.substring(i * 8, i * 8 + 8), 2);
        }
        byte[] result = new byte[100];
        int[] divisor = divisor(18);
        for (int block = 0; block < 2; block++) {
            int[] rest = new int[18];
            for (int i = 0; i < 32; i++) {
                byte value = data[block * 32 + i];
                result[i * 2 + block] = value;
                int factor = (value & 0xFF) ^ rest[0];
                System.arraycopy(rest, 1, rest, 0, 17);
                rest[17] = 0;
                for (int k = 0; k < 18; k++) {
                    rest[k] ^= multiply(divisor[k], factor);
                }
            }
            for (int i = 0; i < 18; i++) {
                result[64 + i * 2 + block] = (byte) rest[i];
            }
        }
        return result;
    }

    private static void append(StringBuilder bits, int value, int length) {
        for (int i = length - 1; i >= 0; i--) {
            bits.append((value >> i) & 1);
        }
    }

    /** Perkalian di GF(256) dengan polinom 0x11D. */
    private static int multiply(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    private static int[] divisor(int degree) {
        int[] result = new int[degree];
        result[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                result[j] = multiply(result[j], root);
                if (j + 1 < degree) {
                    result[j] ^= result[j + 1];
                }
            }
            root = multiply(root, 2);
        }
        return result;
    }

    private void set(int x, int y, boolean value) {
        dark[y][x] = value;
        fixed[y][x] = true;
    }

    private void patterns() {
        for (int i = 0; i < SIZE; i++) {
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        finder(3, 3);
        finder(SIZE - 4, 3);
        finder(3, SIZE - 4);
        for (int y = -2; y <= 2; y++) {
            for (int x = -2; x <= 2; x++) {
                set(26 + x, 26 + y, Math.max(Math.abs(x), Math.abs(y)) != 1);
            }
        }
        // Info format untuk koreksi M dengan mask 0.
        int format = 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean bit = ((format >> i) & 1) != 0;
            if (i < 8) {
                set(8, i < 6 ? i : i + 1, bit);
                set(SIZE - 1 - i, 8, bit);
            } else {
                set(i == 8 ? 7 : 14 - i, 8, bit);
                set(8, SIZE - 15 + i, bit);
            }
        }
        set(8, SIZE - 8, true);
    }

    private void finder(int cx, int cy) {
        for (int y = -4; y <= 4; y++) {
            for (int x = -4; x <= 4; x++) {
                int d = Math.max(Math.abs(x), Math.abs(y));
                if (cx + x >= 0 && cx + x < SIZE && cy + y >= 0 && cy + y < SIZE) {
                    set(cx + x, cy + y, d != 2 && d != 4);
                }
            }
        }
    }

    /** Zig-zag dari kanan bawah, sekaligus menerapkan mask 0. */
    private void place(byte[] data) {
        int i = 0;
        for (int right = SIZE - 1; right >= 1; right -= 2) {
            if (right == 6) {
                right = 5;
            }
            for (int step = 0; step < SIZE; step++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    int y = ((right + 1) & 2) == 0 ? SIZE - 1 - step : step;
                    if (fixed[y][x]) {
                        continue;
                    }
                    boolean bit = i < data.length * 8 && ((data[i >> 3] >> (7 - (i & 7))) & 1) != 0;
                    i++;
                    dark[y][x] = bit ^ ((x + y) % 2 == 0);
                }
            }
        }
    }
}
