package nom.tam.image;

/*-
 * #%L
 * nom.tam.fits
 * %%
 * Copyright (C) 1996 - 2026 nom-tam-fits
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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

import nom.tam.fits.FitsException;
import nom.tam.fits.FitsFactory;
import nom.tam.fits.ReadBoundsException;
import nom.tam.util.ArrayFuncs;
import nom.tam.util.ByteBufferInputStream;
import nom.tam.util.ByteBufferOutputStream;
import nom.tam.util.FitsInputStream;
import nom.tam.util.FitsOutputStream;
import nom.tam.util.type.ElementType;

public abstract class AbstractImageTiler implements ImageTiler {

    protected Class<?> base;
    protected int[] dims;

    protected AbstractImageTiler() {

    }

    protected AbstractImageTiler(Class<?> primitiveType, int[] imageSize) {
        this();
        setImageType(primitiveType);
        setImageSize(imageSize);
    }

    protected void setImageType(Class<?> primitiveType) {
        base = primitiveType;
    }

    protected void setImageSize(int[] size) {
        dims = Arrays.copyOf(size, size.length);
    }

    @Override
    public Object getTile(int[] start, int[] lengths, int[] steps) throws ReadBoundsException, FitsException, IOException {
        int elementSize = ElementType.forClass(getImageType()).size();
        long pixels = countPixels(start, lengths, steps);

        // Allocate the buffer into which we extract the tile data
        if (pixels * elementSize > Integer.MAX_VALUE) {
            throw new ReadBoundsException("Tile data exceeds max. Java byte buffer size");
        }
        ByteBuffer buf = ByteBuffer.wrap(new byte[(int) (pixels * elementSize)]);

        // Write to byte buffer (needed if sparse sampling)
        try (ByteBufferOutputStream out = new ByteBufferOutputStream(buf);
                FitsOutputStream fout = new FitsOutputStream(out)) {
            writeTile(fout, start, lengths, steps);
        }

        // Allocate output array
        Object array = ArrayFuncs.newInstance(getImageType(), (int) pixels);

        // Read the extracted tile data back from the buffer
        buf.rewind();
        try (ByteBufferInputStream in = new ByteBufferInputStream(buf); FitsInputStream fin = new FitsInputStream(in)) {
            fin.readArrayFully(array);
        }

        return array;
    }

    @Override
    public Object getMultidimTile(int[] start, int[] lengths, int[] steps)
            throws ReadBoundsException, FitsException, IOException {

        int elementSize = ElementType.forClass(getImageType()).size();
        long pixels = countPixels(start, lengths, steps);

        // Allocate the buffer into which we extract the tile data
        if (pixels * elementSize > Integer.MAX_VALUE) {
            throw new ReadBoundsException("Tile data exceeds max. Java byte buffer size");
        }
        ByteBuffer buf = ByteBuffer.wrap(new byte[(int) (pixels * elementSize)]);

        // Write to byte buffer (needed if sparse sampling)
        try (ByteBufferOutputStream out = new ByteBufferOutputStream(buf);
                FitsOutputStream fout = new FitsOutputStream(out)) {
            writeTile(fout, start, lengths, steps);
        }

        // Allocate output array
        int[] tileSize = new int[getNumberOfDimensions()];
        for (int i = 0; i < getNumberOfDimensions(); i++) {
            tileSize[i] = (int) ((long) lengths[i] + steps[i] - 1) / steps[i];
        }
        Object array = ArrayFuncs.newInstance(getImageType(), tileSize);

        // Read the extracted tile data back from the buffer
        buf.rewind();
        try (ByteBufferInputStream in = new ByteBufferInputStream(buf); FitsInputStream fin = new FitsInputStream(in)) {
            fin.readArrayFully(array);
        }

        return array;
    }

    @Override
    public final Class<?> getImageType() {
        return base;
    }

    @Override
    public final int getNumberOfDimensions() {
        return dims == null ? 0 : dims.length;
    }

    @Override
    public final int[] getImageDimensions() {
        return dims == null ? null : Arrays.copyOf(dims, dims.length);
    }

    protected void checkDim(int[] n) throws FitsException {
        if (n.length != getNumberOfDimensions()) {
            throw new FitsException(
                    "mismatched tile dimensions, got " + n.length + ", expected " + getNumberOfDimensions());
        }
    }

    protected long countPixels(int[] start, int[] lengths, int[] steps) throws FitsException {
        checkDim(start);
        checkDim(lengths);

        if (steps == null) {
            steps = new int[dims.length];
            Arrays.fill(steps, 1);
        } else {
            checkDim(steps);
        }

        long arraySize = 1L;
        for (int i = 0; i < dims.length; i++) {
            if (start[i] < 0 || lengths[i] < 0 || start[i] + lengths[i] > dims[i]) {
                throw new FitsException("start[" + i + "] = " + start[i] + ", length[" + i + "] = " + lengths[i]
                        + " vs size[" + i + "] = " + dims[i]);
            }
            if (steps[i] < 1) {
                throw new FitsException("Step value cannot be less than 1 (step[" + i + "] = " + steps[i] + ")");
            }
            arraySize *= ((long) lengths[i] + steps[i] - 1) / steps[i];
        }

        return arraySize;
    }

    protected void checkReadBounds(long count) throws IOException, ReadBoundsException {
        int elementSize = ElementType.forClass(base).size();

        long max = Math.min(FitsFactory.getReadBounds(), (long) Integer.MAX_VALUE * elementSize);

        if (count * elementSize > max) {
            throw new ReadBoundsException(
                    "Tile size (" + (count * elementSize) + ") exceeds max. loadable size (" + max + ")");
        }
    }

}
