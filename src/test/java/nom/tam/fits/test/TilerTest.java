package nom.tam.fits.test;

/*
 * #%L
 * nom.tam FITS library
 * %%
 * Copyright (C) 2004 - 2024 nom-tam-fits
 * %%
 * This is free and unencumbered software released into the public domain.
 *
 * Anyone is free to copy, modify, publish, use, compile, sell, or
 * distribute this software, either in source code form or as a compiled
 * binary, for any purpose, commercial or non-commercial, and by any
 * means.
 *
 * In jurisdictions that recognize copyright laws, the author or authors
 * of this software dedicate any and all copyright interest in the
 * software to the public domain. We make this dedication for the benefit
 * of the public at large and to the detriment of our heirs and
 * successors. We intend this dedication to be an overt act of
 * relinquishment in perpetuity of all present and future rights to this
 * software under copyright law.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
 * MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS BE LIABLE FOR ANY CLAIM, DAMAGES OR
 * OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE,
 * ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 * #L%
 */

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Array;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import nom.tam.fits.Fits;
import nom.tam.fits.FitsException;
import nom.tam.fits.ImageHDU;
import nom.tam.image.ImageTiler;
import nom.tam.image.StandardImageTiler;
import nom.tam.util.ArrayDataInput;
import nom.tam.util.ArrayDataOutput;
import nom.tam.util.ArrayFuncs;
import nom.tam.util.FitsFile;
import nom.tam.util.FitsInputStream;
import nom.tam.util.FitsOutputStream;

/**
 * This class tests the ImageTiler. It first creates a FITS file and then reads it back and allows the user to select
 * tiles. The values of the corner and center pixels for the selected tile are displayed. Both file and memory tiles are
 * checked.
 */
@SuppressWarnings("javadoc")
public class TilerTest {

    private boolean doTile(String test, Object data, StandardImageTiler t, int x, int y, int nx, int ny) throws Exception {

        Class<?> baseClass = ArrayFuncs.getBaseClass(data);
        Object tile = Array.newInstance(baseClass, nx * ny);
        t.getTile(tile, new int[] {y, x}, new int[] {ny, nx});

        float sum0 = 0;
        float sum1 = 0;
        int length = Array.getLength(tile);
        for (int i = 0; i < nx; i++) {
            for (int j = 0; j < ny; j++) {
                int tileOffset = i + j * nx;
                if (tileOffset >= length) {
                    return false;
                }
                sum0 += ((Number) Array.get(tile, tileOffset)).doubleValue();
                try {
                    sum1 += ((Number) Array.get(Array.get(data, j + y), i + x)).doubleValue();
                } catch (ArrayIndexOutOfBoundsException e) {
                    return false;
                }
            }
        }

        Assertions.assertEquals(sum0, sum1, 0);

        return true;
    }

    private void doTile2(String test, Object data, StandardImageTiler t, int x, int y, int nx, int ny) throws Exception {

        Object tile = t.getTile(new int[] {y, x}, new int[] {ny, nx});

        float sum0 = 0;
        float sum1 = 0;

        int length = Array.getLength(tile);
        for (int i = 0; i < nx; i++) {
            for (int j = 0; j < ny; j++) {
                int tileOffset = i + j * nx;
                if (tileOffset < length) {
                    sum0 += ((Number) Array.get(tile, tileOffset)).doubleValue();
                    sum1 += ((Number) Array.get(Array.get(data, j + y), i + x)).doubleValue();
                }
            }
        }

        Assertions.assertEquals(sum0, sum1, 0);
    }

    private void doTile2Sparse(String test, Object data, StandardImageTiler t, int x, int y, int nx, int ny)
            throws Exception {

        int stepx = 2, stepy = 3;

        Object tile = t.getTile(new int[] {y, x}, new int[] {ny, nx}, new int[] {stepy, stepx});

        nx = (nx + stepx - 1) / stepx;
        ny = (ny + stepy - 1) / stepy;

        int length = Array.getLength(tile);
        Assertions.assertEquals(nx * ny, length);

        float sum0 = 0.0F, sum1 = 0.0F;

        for (int i = 0; i < nx; i++) {
            for (int j = 0; j < ny; j++) {
                int tileOffset = i + j * nx;
                if (tileOffset < length) {
                    double tval = ((Number) Array.get(tile, tileOffset)).doubleValue();
                    double val = ((Number) Array.get(Array.get(data, stepy * j + y), stepx * i + x)).doubleValue();
                    Assertions.assertEquals(val, tval, 0.0, "[" + i + ", " + j + "]");
                }
            }
        }

        Assertions.assertEquals(sum0, sum1, 0);
    }

    private void doTile3(final String test, final Object data, final ImageTiler t, final int x, final int y, final int nx,
            final int ny) throws Exception {
        final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();

        try (final ArrayDataOutput output = new FitsOutputStream(byteArrayOutputStream)) {
            t.getTile(output, new int[] {y, x}, new int[] {ny, nx});
        }

        float resultSum = 0;
        float expectedSum = 0;
        final ByteArrayInputStream byteArrayInputStream = new ByteArrayInputStream(byteArrayOutputStream.toByteArray());

        final Class<?> type = ArrayFuncs.getBaseClass(data);
        final Object testOutput = ArrayFuncs.newInstance(type, ny * nx);

        try (final ArrayDataInput input = new FitsInputStream(byteArrayInputStream)) {
            input.readLArray(testOutput);
        }

        int length = Array.getLength(testOutput);
        for (int i = 0; i < nx; i++) {
            for (int j = 0; j < ny; j++) {
                int tileOffset = i + j * nx;
                if (tileOffset < length) {
                    resultSum += ((Number) Array.get(testOutput, tileOffset)).doubleValue();
                    expectedSum += ((Number) Array.get(Array.get(data, j + y), i + x)).doubleValue();
                }
            }
        }

        Assertions.assertEquals(expectedSum, resultSum, 0);
    }

    @Test
    public void testFloat() throws Exception {

        float[][] data = new float[300][300];
        for (int i = 0; i < 300; i++) {
            for (int j = 0; j < 300; j++) {
                data[i][j] = 1000 * i + j;
            }
        }
        doTest(data, "float");
    }

    @Test
    public void testDouble() throws Exception {

        double[][] data = new double[300][300];
        for (int i = 0; i < 300; i++) {
            for (int j = 0; j < 300; j++) {
                data[i][j] = 1000 * i + j;
            }
        }
        doTest(data, "double");
    }

    @Test
    public void testInt() throws Exception {

        int[][] data = new int[300][300];
        for (int i = 0; i < 300; i++) {
            for (int j = 0; j < 300; j++) {
                data[i][j] = 1000 * i + j;
            }
        }
        doTest(data, "int");
    }

    @Test
    public void testShort() throws Exception {

        short[][] data = new short[300][300];
        for (int i = 0; i < 300; i++) {
            for (int j = 0; j < 300; j++) {
                data[i][j] = (short) (1000 * i + j);
            }
        }
        doTest(data, "short");
    }

    @Test
    public void testByte() throws Exception {

        byte[][] data = new byte[300][300];
        for (int i = 0; i < 300; i++) {
            for (int j = 0; j < 300; j++) {
                data[i][j] = (byte) (1000 * i + j);
            }
        }
        doTest(data, "byte");
    }

    @Test
    public void testLong() throws Exception {

        long[][] data = new long[300][300];
        for (int i = 0; i < 300; i++) {
            for (int j = 0; j < 300; j++) {
                data[i][j] = 1000 * i + j;
            }
        }
        doTest(data, "long");
    }

    private void doTest(Object data, String suffix) throws Exception {
        try (Fits f = new Fits(); FitsFile bf = new FitsFile("target/tiler" + suffix + ".fits", "rw")) {
            f.addHDU(Fits.makeHDU(data));
            f.write(bf);
        }

        try (Fits f = new Fits("target/tiler" + suffix + ".fits")) {
            ImageHDU h = (ImageHDU) f.readHDU();

            StandardImageTiler t = h.getTiler();
            doTile("t1", data, t, 200, 200, 50, 50);
            doTile2("t2", data, t, 200, 200, 50, 50);
            doTile2Sparse("t2-sparse", data, t, 200, 200, 50, 50);
            doTile3("t3", data, t, 200, 200, 50, 50);

            doTile("t1.2", data, t, 133, 133, 72, 26);
            doTile2("t2.2", data, t, 133, 133, 72, 26);
            doTile2Sparse("t2.2-sparse", data, t, 133, 133, 72, 26);
            doTile3("t3.2", data, t, 133, 133, 72, 26);

            h.getData().getKernel();
            doTile("t1.3", data, t, 200, 200, 50, 50);
            doTile2("t2.3", data, t, 200, 200, 50, 50);
            doTile2Sparse("t2.3-sparse", data, t, 200, 200, 50, 50);
            doTile3("t3.3", data, t, 200, 200, 50, 50);

            doTile("t1.4", data, t, 133, 133, 72, 26);
            doTile2("t2.4", data, t, 133, 133, 72, 26);
            doTile2Sparse("t2.4-sparse", data, t, 133, 133, 72, 26);
            doTile3("t3.4", data, t, 133, 133, 72, 26);

            Assertions.assertFalse(doTile("t5", data, t, 500, 500, 72, 26));

            Assertions.assertThrows(FitsException.class, () -> doTile2("t2-exception", data, t, 500, 500, 72, 26));
            Assertions.assertThrows(IOException.class, () -> doTile3("t3-exception", data, t, 500, 500, 72, 26));
            Assertions.assertThrows(FitsException.class, () -> t.getTile(new int[] {-10, -10}, new int[] {20, 20}));
            Assertions.assertThrows(FitsException.class, () -> t.getTile(new int[] {10, 10}, new int[] {20}));
        }
    }
}
