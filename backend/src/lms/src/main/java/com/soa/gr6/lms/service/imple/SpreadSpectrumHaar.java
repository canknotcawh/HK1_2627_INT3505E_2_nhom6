package com.soa.gr6.lms.service.imple;

final class SpreadSpectrumHaar {
    static final int SIZE = 128;
    private static final double SCALE = 1 / StrictMath.sqrt(2);

    private SpreadSpectrumHaar() {}

    static void forward(double[] data) {
        double[] line = new double[SIZE];
        for (int size = SIZE; size >= SIZE / 2; size /= 2) {
            for (int y = 0; y < size; y++) forwardLine(data, line, y * SIZE, 1, size);
            for (int x = 0; x < size; x++) forwardLine(data, line, x, SIZE, size);
        }
    }

    static void inverse(double[] data) {
        double[] line = new double[SIZE];
        for (int size = SIZE / 2; size <= SIZE; size *= 2) {
            for (int x = 0; x < size; x++) inverseLine(data, line, x, SIZE, size);
            for (int y = 0; y < size; y++) inverseLine(data, line, y * SIZE, 1, size);
        }
    }

    private static void forwardLine(double[] data, double[] line, int start, int stride, int size) {
        int half = size / 2;
        for (int i = 0; i < half; i++) {
            double a = data[start + 2 * i * stride];
            double b = data[start + (2 * i + 1) * stride];
            line[i] = (a + b) * SCALE;
            line[i + half] = (a - b) * SCALE;
        }
        for (int i = 0; i < size; i++) data[start + i * stride] = line[i];
    }

    private static void inverseLine(double[] data, double[] line, int start, int stride, int size) {
        int half = size / 2;
        for (int i = 0; i < half; i++) {
            double a = data[start + i * stride];
            double b = data[start + (i + half) * stride];
            line[2 * i] = (a + b) * SCALE;
            line[2 * i + 1] = (a - b) * SCALE;
        }
        for (int i = 0; i < size; i++) data[start + i * stride] = line[i];
    }
}
