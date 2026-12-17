package nom.tam.image.compression;

import java.io.IOException;
import java.lang.reflect.Array;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.util.Arrays;

import nom.tam.fits.BinaryTable;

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

import nom.tam.fits.FitsException;
import nom.tam.fits.Header;
import nom.tam.fits.ReadBoundsException;
import nom.tam.fits.compression.algorithm.api.ICompressOption;
import nom.tam.fits.compression.algorithm.api.ICompressorControl;
import nom.tam.fits.compression.algorithm.quant.QuantizeOption;
import nom.tam.fits.header.Compression;
import nom.tam.image.ImageTiler;
import nom.tam.image.StandardImageTiler;
import nom.tam.image.compression.hdu.CompressedImageHDU;
import nom.tam.util.ArrayDataOutput;
import nom.tam.util.ArrayFuncs;
import nom.tam.util.ByteBufferInputStream;
import nom.tam.util.FitsInputStream;
import nom.tam.util.type.ElementType;

/**
 * Class to extract individually compressed tiles from a compressed image. This class supports the FITS 3.0 standard and
 * up, and will stream the results to a provided {@link nom.tam.util.ArrayDataOutput}.
 * 
 * @see nom.tam.image.compression.hdu.CompressedImageHDU
 */
public class CompressedImageTiler implements ImageTiler {
    private final CompressedImageHDU compressedImageHDU;

    private Class<?> imageType;
    private ElementType<Buffer> bufferType;
    private int[] imageDims;
    private int[] tileDims;
    private ICompressorControl compressor;
    private ICompressorControl gzipCompressor;
    private ICompressOption headerCompressOption;

    /**
     * Only public constructor. This will pull commonly accessed elements (header, data) from the HDU.
     *
     * @param compressedImageHDU The compressed Image HDU.
     */
    public CompressedImageTiler(final CompressedImageHDU compressedImageHDU) {
        this.compressedImageHDU = compressedImageHDU;
        init();
    }

    private void init() {
        final Header header = compressedImageHDU.getHeader();

        bufferType = ElementType.forBitpix(header.getIntValue(Compression.ZBITPIX));
        imageType = bufferType.primitiveClass();

        final int n = header.getIntValue(Compression.ZNAXIS);

        imageDims = new int[n];
        for (int i = 1; i <= n; i++) {
            imageDims[n - i] = header.getIntValue(Compression.ZNAXISn.n(i));
        }

        tileDims = new int[] {compressedImageHDU.getTileHeight(), compressedImageHDU.getTileWidth()};

        compressor = compressedImageHDU.getCompressorControl();
        gzipCompressor = compressedImageHDU.getGZipCompressorControl();
        headerCompressOption = compressedImageHDU.getHeaderCompressOptions();
    }

    @Override
    public long checkTileParms(int[] start, int[] lengths, int[] steps) throws FitsException {
        checkDims(start);
        checkDims(lengths);
        checkDims(steps);

        long arraySize = 1L;

        int[] imageSize = getImageDimensions();

        // Unlike standard tiles, we allow the tile size to exceed the image bounds for compatibility reasons.
        for (int i = 0; i < imageDims.length; i++) {
            if (start[i] < 0 || lengths[i] < 0) {
                throw new FitsException("start[" + i + "] = " + start[i] + ", length[" + i + "] = " + lengths[i]);
            }

            if (steps[i] < 1) {
                throw new FitsException("Step value cannot be less than 1 (step[" + i + "] = " + steps[i] + ")");
            }

            long len = Math.min(lengths[i], imageSize[i] - start[i]);
            arraySize *= (len + steps[i] - 1) / steps[i];
        }

        return arraySize;
    }

    @Override
    public void writeTile(final ArrayDataOutput output, final int[] corners, final int[] lengths, final int[] steps)
            throws FitsException, IOException {
        checkTileParms(corners, lengths, steps);

        final int n = imageDims.length;
        final int[] posits = new int[n];

        // This is the step value for this segment (current row)
        final int segmentStepValue = steps[n - 1];
        final int segment = lengths[n - 1];

        System.arraycopy(corners, 0, posits, 0, n);

        do {
            // This implies there is some overlap in the last index (in conjunction with other tests)
            final int mx = imageDims.length - 1;

            if (isValidSegment(posits[mx], lengths[mx], imageDims[mx])) {
                int stepOffset = 0;
                int pixelsRead = 0;
                final int[] tileRowPositions = new int[n];
                System.arraycopy(posits, 0, tileRowPositions, 0, n);
                while (pixelsRead < segment) {
                    final int[] tileOffsets = getTileRemainder(tileRowPositions);

                    // Multidimensional array
                    final Object tileData = getDecompressedTileData(tileRowPositions);
                    final StandardImageTiler standardImageTiler = new StandardImageTiler(null, -1, tileDims, imageType) {
                        @Override
                        protected Object getMemoryImage() {
                            return tileData;
                        }
                    };
                    final int remaining = segment - pixelsRead;

                    // Apply any remaining steps that didn't get read from the last tile.
                    tileOffsets[mx] += stepOffset;
                    final int segmentLength = Math.min(segment, tileDims[mx] - tileOffsets[mx]);
                    final int tileReadLength = Math.max(1, Math.min(remaining, segmentLength));

                    final int[] tileReadLengths = new int[tileDims.length];
                    Arrays.fill(tileReadLengths, 1);
                    tileReadLengths[tileReadLengths.length - 1] = tileReadLength;

                    final int[] tileSteps = new int[tileDims.length];
                    Arrays.fill(tileSteps, 1);
                    tileSteps[tileSteps.length - 1] = segmentStepValue;

                    // Slice out a 1-dimensional array as we're reading Pixels row by row.
                    standardImageTiler.getTile(output, tileOffsets, tileReadLengths, tileSteps);
                    final int unreadSteps = tileReadLength % segmentStepValue;

                    stepOffset = (unreadSteps > 0) ? segmentStepValue - unreadSteps : 0;
                    pixelsRead += tileReadLength;
                    tileRowPositions[mx] = tileRowPositions[mx] + tileReadLength;
                }
            }
        } while (incrementPosition(corners, posits, lengths, steps));

        output.flush();
    }

    /**
     * Obtain the multidimensional decompressed array of values for the tile, which contains the given position.
     *
     * @param  positions                      The location to obtain the tile.
     *
     * @return                                N-dimensional array of byte values.
     *
     * @throws ArrayIndexOutOfBoundsException if the table does not contain data for the given row index.
     * @throws FitsException                  For any header read errors.
     * @throws IOException                    if the tile data could not be accessed from the input.
     */
    private Object getDecompressedTileData(final int[] positions)
            throws ArrayIndexOutOfBoundsException, FitsException, IOException {
        return getDecompressedTileData(getTileRowIndex(positions));
    }

    /**
     * Returns the 2D data for a single compressed tile in the image.
     * 
     * @param  rowIndex                       the table row index (0-based), which ocntains the compressed data for the
     *                                            given image tile.
     * 
     * @return                                the 2D image tile, reconstructed from the compressed data stored in the
     *                                            specified table row.
     * 
     * @throws ArrayIndexOutOfBoundsException if the table does not contain data for the given row index.
     * @throws FitsException                  if there is no data for the tile, or if there was an error recovering the
     *                                            2D tile.
     * @throws IOException                    if the tile data could not be accessed from the input.
     * 
     * @since                                 1.24
     * 
     * @see                                   #getMultidimTile(int[], int[])
     * @see                                   #getTileRowIndex(int[])
     * @see                                   #getTileRemainder(int[])
     */
    public Object getDecompressedTileData(int rowIndex) throws ArrayIndexOutOfBoundsException, FitsException, IOException {
        if (rowIndex < 0 || rowIndex >= compressedImageHDU.getNRows()) {
            return new FitsException("requested position is outside of the compressed image bounds");
        }

        BinaryTable tab = compressedImageHDU.getData();
        final Object[] row = tab.getRow(rowIndex);

        final int compressedCol = tab.indexOf(Compression.COMPRESSED_DATA_COLUMN);
        if (compressedCol >= 0) {
            final byte[] data = (byte[]) row[compressedCol];
            if (data.length > 0) {
                return ArrayFuncs.curl(decompressRow(row, compressedCol, compressor), tileDims);
            }
        }

        final int gzipCol = tab.indexOf(Compression.GZIP_COMPRESSED_DATA_COLUMN);
        if (gzipCol >= 0) {
            return ArrayFuncs.curl(decompressRow(row, gzipCol, gzipCompressor), tileDims);
        }

        final int uncompressedCol = tab.indexOf(Compression.UNCOMPRESSED_DATA_COLUMN);
        if (uncompressedCol >= 0) {
            byte[] data = (byte[]) row[uncompressedCol];
            ByteBuffer buf = ByteBuffer.wrap(data);

            try (ByteBufferInputStream bis = new ByteBufferInputStream(buf);
                    FitsInputStream in = new FitsInputStream(bis)) {
                Object array = Array.newInstance(imageType, tileDims);
                in.readArrayFully(array);
                return array;
            }
        }

        throw new FitsException("No data found for tile");
    }

    private int[] getTileIndexes(final int[] pixelPositions) {
        final int[] tileIndex = new int[imageDims.length];

        for (int i = 0; i < imageDims.length; i++) {
            tileIndex[i] = pixelPositions[i] / getTileDim(i);
        }

        return tileIndex;
    }

    /**
     * Returns the <i>n</i>-dimensional remainder index of the specified position in the tile that contains that
     * position.
     * 
     * @param  pixelPositions the <i>n</i>-dimensional pixel position in the original image of <i>n</i> dimensions.
     * 
     * @return                the <i>n</i>-dimensional index of the specified mage position in the tile that contains
     *                            thta pixel. Note, that only the last two indices may differ from 0, given that FITS
     *                            compression tiles are always 2D, affecting only the faster changing array indices (the
     *                            first two FITS indices or the last two Java indices).
     * 
     * @since                 1.24
     * 
     * @see                   #getTileRowIndex(int[])
     */
    public int[] getTileRemainder(final int[] pixelPositions) {
        int nm = imageDims.length - tileDims.length;

        int[] rem = new int[imageDims.length];

        for (int i = 0; i < tileDims.length; i++) {
            rem[nm + i] = pixelPositions[nm + i] % tileDims[i];
        }
        return rem;
    }

    /**
     * Decompress the data at row <code>rowNumber</code> and column <code>columnIndex</code>.
     *
     * @param  columnIndex   The column containing the expected compressed data.
     * @param  row           The desired row data.
     *
     * @return               Object array.
     *
     * @throws FitsException If there is no array, or it cannot be decompressed.
     */
    private Object decompressRow(final Object[] row, final int columnIndex, ICompressorControl method)
            throws FitsException {
        final byte[] bytes = (byte[]) row[columnIndex];

        final ICompressOption option = headerCompressOption.copy();
        setRowOptions(option, row);
        return decompressBytes(ByteBuffer.wrap(bytes), method, option).array();
    }

    /**
     * Decompress the given row into a primitive class based Buffer.
     *
     * @param  row        The row array data.
     * @param  compressed The compressed data.
     *
     * @return            Buffer instance. Never null.
     */
    private Buffer decompressBytes(final ByteBuffer compressed, ICompressorControl method, ICompressOption option)
            throws FitsException {
        final Buffer buf = bufferType.newBuffer(getTilePixelCount());
        method.decompress(compressed, buf, option);
        buf.rewind();
        return buf;
    }

    /**
     * Obtain the table row for the given number.
     *
     * @param  pixelPosition The corners of the desired tile.
     *
     * @return               The table row that contains the tile for the given image pixel position, or else -1, if the
     *                           position is outside of the bounds of the compressed image.
     *
     * @throws FitsException If the row doesn't exist, or cannot be read.
     * 
     * @since                1.24
     * 
     * @see                  #getTileRemainder(int[])
     */
    public int getTileRowIndex(final int[] pixelPosition) {
        final int[] tileCounts = getTileCounts();
        final int[] tileIndex = getTileIndexes(pixelPosition);

        int row = tileIndex[0];

        for (int i = 1; i < tileDims.length; i++) {
            row *= tileCounts[i - 1];
            row += tileIndex[i];
        }

        if (row < 0 || row > compressedImageHDU.getNRows()) {
            return -1;
        }

        return row;
    }

    @Override
    public Object getCompleteImage() throws ReadBoundsException, IOException {
        return compressedImageHDU.asImageHDU().getKernel();
    }

    private void setRowOptions(final ICompressOption option, final Object[] row) {
        if (option instanceof QuantizeOption) {
            BinaryTable tab = compressedImageHDU.getData();
            QuantizeOption qo = (QuantizeOption) option;

            final int scaleCol = tab.indexOf(Compression.ZSCALE_COLUMN);
            final int zeroCol = tab.indexOf(Compression.ZZERO_COLUMN);

            qo.setBScale(scaleCol >= 0 ? ((double[]) row[scaleCol])[0] : Double.NaN);
            qo.setBZero(zeroCol >= 0 ? ((double[]) row[zeroCol])[0] : Double.NaN);
        }
    }

    @Override
    public int getNumberOfDimensions() {
        return imageDims.length;
    }

    private int[] getTileCounts() throws FitsException {
        final int n = getNumberOfDimensions();
        final int[] tableDims = new int[n];

        for (int i = 0; i < n; i++) {
            int imageLength = imageDims[i];
            int tileLength = getTileDim(i);
            tableDims[n - 1 - i] = (int) (((long) imageLength + tileLength - 1) / tileLength);
        }

        return tableDims;
    }

    @Override
    public final Class<?> getImageType() {
        return imageType;
    }

    /**
     * Returns the type of buffer that may be used for holding decompressed data.
     * 
     * @return the buffer element type for the decompressed data.
     * 
     * @since  1.24
     * 
     * @see    #getImageType()
     */
    public final ElementType<Buffer> getBufferType() {
        return bufferType;
    }

    /**
     * Obtain the full image dimensions of the image that is represented by this compressed binary table.
     *
     * @return The image dimensions.
     */
    @Override
    public int[] getImageDimensions() {
        return Arrays.copyOf(imageDims, imageDims.length);
    }

    /**
     * Return the tile height, that is the number of pixel rows in the 2D image tile.
     * 
     * @return [pixels] the number of pixel rows in the tile, in other words the height of the tile.
     * 
     * @since  1.24
     * 
     * @see    #getTileWidth()
     */
    public final int getTileHeight() {
        return tileDims[0];
    }

    /**
     * Return the tile width, that is the number of pixel columns in the 2D image tile.
     * 
     * @return [pixels] the number of pixel columns in the tile, in other words the width of the tile.
     * 
     * @since  1.24
     * 
     * @see    #getTileWidth()
     */
    public final int getTileWidth() {
        return tileDims[1];
    }

    private int getTileDim(int dim) {
        int i = dim - imageDims.length + 2;
        return i < 0 ? 1 : tileDims[i];
    }

    private long getTilePixelCount() {
        long size = 1L;
        for (int i = 0; i < tileDims.length; i++) {
            size *= tileDims[i];
        }
        return size;
    }

    /**
     * Increment the offset within the position array. Note that we never look at the last index since we copy data a
     * block at a time and not byte by byte.
     *
     * @param  start   The starting corner values.
     * @param  current The current offsets.
     * @param  lengths The desired dimensions of the subset.
     * @param  steps   The amount to increment by.
     *
     * @return         <code>true</code> if the current array was changed
     */
    static boolean incrementPosition(int[] start, int[] current, int[] lengths, int[] steps) {
        for (int i = start.length - 2; i >= 0; i--) {
            if (current[i] - start[i] < lengths[i] - steps[i]) {
                current[i] += steps[i];
                if (start.length - 1 - (i + 1) >= 0) {
                    System.arraycopy(start, i + 1, current, i + 1, start.length - 1 - (i + 1));
                }
                return true;
            }
        }
        return false;
    }

    /**
     * Easily testable static function to ensure the next requested segment of a Tile fits.
     *
     * @param  position  The current position.
     * @param  length    The requested length.
     * @param  dimension The dimension of the current axis.
     *
     * @return           True if valid, False otherwise.
     */
    static boolean isValidSegment(final int position, final int length, final int dimension) {
        return position + length >= 0 && position < dimension;
    }

}
