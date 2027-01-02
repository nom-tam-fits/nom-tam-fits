/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */
package nom.tam.image;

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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

import nom.tam.fits.FitsException;
import nom.tam.fits.FitsFactory;
import nom.tam.fits.ReadBoundsException;
import nom.tam.util.ArrayDataOutput;
import nom.tam.util.ArrayFuncs;
import nom.tam.util.ByteBufferInputStream;
import nom.tam.util.ByteBufferOutputStream;
import nom.tam.util.FitsInputStream;
import nom.tam.util.FitsOutputStream;
import nom.tam.util.type.ElementType;

/**
 * Image tiling interface. This interface supports general multi-dimensional tiling. However, FITS tiles are always
 * 2-dimentional, but really images of any dimensions may be covered with 2D tiles.
 * 
 * @author tmcglynn, Attila Kovacs
 */
public interface ImageTiler {

    /**
     * Returns the entire image reconstructed from the available tiles.
     * 
     * @return               the complete reconstructed image from the available tiles, as a Java array. This may be an
     *                           array of promitives (such as <code>float[][]</code>) for images, or an
     *                           <code>Object[]</code> for binary tables.
     * 
     * @throws FitsException if the complete image exceeds the maximum loadable size set via
     *                           {@link nom.tam.fits.FitsFactory#getReadBounds()}, or the data does not fully conform to
     *                           the FITS standard.
     * @throws IOException   if there was an error accessing the tile data from the input.
     * 
     * @see                  #getTile(int[], int[])
     * @see                  nom.tam.fits.FitsFactory#getReadBounds()
     */
    Object getCompleteImage() throws FitsException, IOException;

    /**
     * Returns a tile from the image of the specified size at the specified location. An image tile is returned as a
     * one-dimensional array although the image will normally be multidimensional.
     * 
     * @param  start                          the pixels indices where the tile starts in the full image. The array
     *                                            should contain a value for each image dimension.
     * @param  lengths                        the tile size in pixels. The array should contain a value for each image
     *                                            dimension. For the supported 2D tiles, the values beyond the first two
     *                                            entries should be set to 1.
     * 
     * @return                                a Java array containing data for the requested tile. This will always be a
     *                                            flattened 1D array, even if the image is multidimensional
     * 
     * @throws ArrayIndexOutOfBoundsException if the tile is too big to fit into a flattened 1D array.
     * @throws ReadBoundsException            if the tile size exceeds the current read size limit.
     * @throws IOException                    if there was an error accessing the tile data from the input, or the tile
     *                                            is invalid or not fully contained inside the image.
     * 
     * @see                                   #getTile(Object, int[], int[])
     * @see                                   #getTile(int[], int[], int[])
     * @see                                   #getCompleteImage()
     */
    default Object getTile(int[] start, int[] lengths)
            throws ArrayIndexOutOfBoundsException, ReadBoundsException, IOException {
        final int[] steps = new int[getImageDimensions().length];
        Arrays.fill(steps, 1);
        return getTile(start, lengths, steps);
    }

    /**
     * Returns a sparsely sampled tile from the image of the specified size at the specified location.
     * 
     * @param  start                          the pixels indices where the tile starts in the full image. The array
     *                                            should contain a value for each image dimension.
     * @param  lengths                        the tile size in pixels. The array should contain a value for each image
     *                                            dimension. For the supported 2D tiles, the values beyond the first two
     *                                            entries should be set to 1.
     * @param  steps                          the sampling frequency of the original image, in pixels. The array should
     *                                            contain a value for each image dimension.
     * 
     * @return                                a Java array containing data for the requested tile. This will always be a
     *                                            flattened 1D array, even if the image is multidimensional
     * 
     * @throws ArrayIndexOutOfBoundsException if the tile is too big to fit into a flattened 1D array.
     * @throws ReadBoundsException            if the tile size exceeds the current read size limit.
     * @throws IOException                    if there was an error accessing the tile data from the input, or the tile
     *                                            is invalid or not fully contained inside the image.
     * 
     * @see                                   #getTile(Object, int[], int[], int[])
     * @see                                   #getTile(int[], int[])
     * @see                                   #getCompleteImage()
     */
    default Object getTile(int[] start, int[] lengths, int[] steps)
            throws ArrayIndexOutOfBoundsException, ReadBoundsException, IOException {
        int elementSize = ElementType.forClass(getImageType()).size();
        long pixels = checkTileParms(start, lengths, steps);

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

    /**
     * Returns a sparsely sampled tile from the image of the specified size at the specified location, with the same
     * dimensionality as the image itself
     * 
     * @param  start               the pixels indices where the tile starts in the full image. The array should contain
     *                                 a value for each image dimension.
     * @param  lengths             the tile size in the original image, in pixels. The array should have values &gt;=1
     *                                 for each image dimension.
     * @param  steps               the sampling intervals of the original image, in pixels. The array should contain a
     *                                 value &gt;=1 for each image dimension.
     * 
     * @return                     a multidimensional Java array containing data for the requested tile
     *
     * @throws ReadBoundsException if the requested tile size exceeds the maximum loadable image size reported by
     *                                 {@link nom.tam.fits.FitsFactory#getReadBounds()}.
     * @throws FitsException       if the tile is not valid for the image, or the image properties are not accessible.
     * @throws IOException         if there was an error accessing the tile data from the input, which may be because
     *                                 the tile is not fully contained in the image.
     * 
     * @since                      1.24
     * 
     * @see                        #getTile(Object, int[], int[], int[])
     * @see                        #getTile(int[], int[])
     * @see                        #getCompleteImage()
     */
    default Object getMultidimTile(int[] start, int[] lengths, int[] steps)
            throws ReadBoundsException, FitsException, IOException {

        int elementSize = ElementType.forClass(getImageType()).size();
        long pixels = checkTileParms(start, lengths, steps);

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

    /**
     * Returns a tile from the image of the specified size at the specified location, with the same dimensionality as
     * the image itself.
     * 
     * @param  start               the pixels indices where the tile starts in the full image. The array should contain
     *                                 a value for each image dimension.
     * @param  lengths             the tile size in pixels. The array should contain a value for each image dimension.
     *                                 For the supported 2D tiles, the values beyond the first two entries should be set
     *                                 to 1.
     * 
     * @return                     a multidimensional Java array containing data for the requested tile.
     * 
     * @throws ReadBoundsException if the requested tile size exceeds the maximum loadable image size reported by
     *                                 {@link nom.tam.fits.FitsFactory#getReadBounds()}.
     * @throws FitsException       if the tile is not valid for the image, or the image properties are not accessible.
     * @throws IOException         if there was an error accessing the tile data from the input, which may be because
     *                                 the tile is not fully contained in the image.
     * 
     * @since                      1.24
     * 
     * @see                        #getMultidimTile(int[], int[], int[])
     * @see                        #getTile(int[], int[])
     */
    default Object getMultidimTile(int[] start, int[] lengths) throws ReadBoundsException, FitsException, IOException {
        final int[] steps = new int[getImageDimensions().length];
        Arrays.fill(steps, 1);
        return getMultidimTile(start, lengths, steps);
    }

    /**
     * Fills the supplied array or output stream with the data from an image tile of the specified size at the specified
     * location.
     * 
     * @param  output        A one-dimensional output array or stream. Data not within the valid limits of the image
     *                           will be left unchanged. For an array, the length should be the product of lengths.
     *                           Optionally provide an {@link nom.tam.util.ArrayDataOutput} to stream out data and not
     *                           fill memory; useful for web applications.
     * @param  start         the pixels indices where the tile starts in the full image. The array should contain a
     *                           value for each image dimension.
     * @param  lengths       the tile size in pixels. The array should contain a value for each image dimension. For the
     *                           supported 2D tiles, the values beyond the first two entries should be set to 1.
     * 
     * @throws FitsException if the tile is not valid for the image, or the image properties are not accessible.
     * @throws IOException   if there was an error writing the tile to the output, which may be because the tile is not
     *                           fully contained in the image.
     * 
     * @see                  #getTile(Object, int[], int[])
     * @see                  #getTile(int[], int[], int[])
     * @see                  #getCompleteImage()
     */
    default void getTile(Object output, int[] start, int[] lengths) throws FitsException, IOException {
        final int[] steps = new int[start.length];
        Arrays.fill(steps, 1);
        getTile(output, start, lengths, steps);
    }

    /**
     * Fills the supplied array our output stream with the sparsely sampled data from an image tile of the specified
     * size at the specified location.
     * 
     * @param  output        A one-dimensional output array or stream. Data not within the valid limits of the image
     *                           will be left unchanged. For an array, the length should be the product of lengths.
     *                           Optionally provide an {@link nom.tam.util.ArrayDataOutput} to stream out data and not
     *                           fill memory; useful for web applications.
     * @param  start         the pixels indices where the tile starts in the full image. The array should contain a
     *                           value for each image dimension.
     * @param  lengths       the tile size in pixels. The array should contain a value for each image dimension. For the
     *                           supported 2D tiles, the values beyond the first two entries should be set to 1.
     * @param  steps         the sampling frequency of the original image, in pixels. The array should contain a value
     *                           for each image dimension.
     * 
     * @throws FitsException if the tile is not valid for the image, or the image properties are not accessible.
     * @throws IOException   if there was an error writing the tile to the output, which may be because the tile is not
     *                           fully contained in the image.
     * 
     * @see                  #getTile(Object, int[], int[])
     * @see                  #getTile(int[], int[], int[])
     * @see                  #getCompleteImage()
     */
    default void getTile(Object output, int[] start, int[] lengths, int[] steps) throws FitsException, IOException {
        if (output == null) {
            throw new NullPointerException();
        }

        if (output instanceof ArrayDataOutput) {
            writeTile((ArrayDataOutput) output, start, lengths, steps);
        } else {
            throw new UnsupportedOperationException(
                    "Tiling into " + output.getClass().getSimpleName() + " is not supported");
        }
    }

    /**
     * Writes the selected image tile data to the specified FITS output file or stream.
     * 
     * @param  output        FITS output file or stream.
     * @param  start         the pixels indices where the tile starts in the full image. The array should contain a
     *                           value for each image dimension.
     * @param  lengths       the tile size in pixels. The array should contain a value for each image dimension. For the
     *                           supported 2D tiles, the values beyond the first two entries should be set to 1.
     * @param  steps         the sampling frequency of the original image, in pixels. The array should contain a value
     *                           for each image dimension.
     *
     * @throws FitsException if the tile is not valid for the image, or the header values could not be retrieved.
     * @throws IOException   if the underlying stream failed
     */
    void writeTile(ArrayDataOutput output, int[] start, int[] lengths, int[] steps) throws FitsException, IOException;

    Class<?> getImageType();

    int getNumberOfDimensions();

    int[] getImageDimensions();

    default void checkDims(int[] n) throws FitsException {
        if (n.length != getNumberOfDimensions()) {
            throw new FitsException(
                    "mismatched tile dimensions, got " + n.length + ", expected " + getNumberOfDimensions());
        }
    }

    default long checkTileParms(int[] start, int[] lengths, int[] steps) throws FitsException {
        checkDims(start);
        checkDims(lengths);
        checkDims(steps);

        long arraySize = 1L;
        int[] dims = getImageDimensions();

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

    default void checkReadBounds(long count, int elementSize) throws IOException, ReadBoundsException {
        long max = Math.min(FitsFactory.getReadBounds(), (long) Integer.MAX_VALUE * elementSize);

        if (count * elementSize > max) {
            throw new ReadBoundsException(
                    "Tile size (" + (count * elementSize) + ") exceeds max. loadable size (" + max + ")");
        }
    }
}
