package nom.tam.image.compression;

import java.io.IOException;
import java.lang.reflect.Array;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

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
import nom.tam.fits.compression.provider.CompressorProvider;
import nom.tam.fits.compression.provider.param.api.ICompressParameters;
import nom.tam.fits.header.Compression;
import nom.tam.fits.header.Standard;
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
    private static final Logger LOGGER = Logger.getLogger(CompressedImageTiler.class.getName());

    private final CompressedImageHDU compressedImageHDU;

    private Class<?> imageType;
    private int[] dims;
    private int[] tileDims;

    private final List<String> columnNames = new ArrayList<>();

    static final int DEFAULT_BLOCK_SIZE = 32;

    /**
     * Only public constructor. This will pull commonly accessed elements (header, data) from the HDU.
     *
     * @param compressedImageHDU The compressed Image HDU.
     */
    public CompressedImageTiler(final CompressedImageHDU compressedImageHDU) {
        this.compressedImageHDU = compressedImageHDU;
        init();
    }

    void init() {
        final int columnCount = compressedImageHDU.getData().getNCols();
        final Header header = compressedImageHDU.getHeader();

        imageType = ElementType.forBitpix(header.getIntValue(Compression.ZBITPIX)).primitiveClass();

        final int n = header.getIntValue(Compression.ZNAXIS);
        dims = new int[n];

        for (int i = 1; i <= n; i++) {
            dims[n - i] = header.getIntValue(Compression.ZNAXISn.n(i));
        }

        tileDims = new int[] {header.getIntValue(Compression.ZTILEn.n(2)), header.getIntValue(Compression.ZTILEn.n(1))};

        for (int index = 0; index < columnCount; index++) {
            final String ttype = header.getStringValue(Standard.TTYPEn.n(index + 1));
            if (ttype != null) {
                addColumn(ttype.trim());
            }
        }
    }

    void addColumn(final String column) {
        columnNames.add(column);
    }

    @Override
    public long checkTileParms(int[] start, int[] lengths, int[] steps) throws FitsException {
        checkDims(start);
        checkDims(lengths);
        checkDims(steps);

        long arraySize = 1L;

        int[] imageSize = getImageDimensions();

        // Unlike standard tiles, we allow the tile size to exceed the image bounds for compatibility reasons.
        for (int i = 0; i < dims.length; i++) {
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

        final int n = dims.length;
        final int[] posits = new int[n];

        // This is the step value for this segment (current row)
        final int segmentStepValue = steps[n - 1];

        final int segment = lengths[n - 1];

        System.arraycopy(corners, 0, posits, 0, n);

        do {
            // This implies there is some overlap in the last index (in conjunction with other tests)
            final int mx = dims.length - 1;
            boolean validSegment = CompressedImageTiler.isValidSegment(posits[mx], lengths[mx], dims[mx]);

            if (validSegment) {
                int stepOffset = 0;
                int pixelsRead = 0;
                final int[] tileRowPositions = new int[n];
                System.arraycopy(posits, 0, tileRowPositions, 0, n);
                while (pixelsRead < segment) {
                    final int[] tileOffsets = getTileOffsets(tileRowPositions);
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
        } while (CompressedImageTiler.incrementPosition(corners, posits, lengths, steps));

        output.flush();
    }

    /**
     * Obtain the multidimensional decompressed array of values for the tile at the given position.
     *
     * @param  positions     The location to obtain the tile.
     *
     * @return               N-dimensional array of values.
     *
     * @throws FitsException For any header read errors.
     */
    Object getDecompressedTileData(final int[] positions) throws FitsException {
        final int compressedCol = columnNames.indexOf(Compression.COMPRESSED_DATA_COLUMN);
        final int gzipCol = columnNames.indexOf(Compression.GZIP_COMPRESSED_DATA_COLUMN);
        final int uncompressedCol = columnNames.indexOf(Compression.UNCOMPRESSED_DATA_COLUMN);

        final Object[] row = getRow(positions);

        if (compressedCol >= 0) {
            final byte[] data = (byte[]) row[compressedCol];
            if (data.length > 0) {
                return ArrayFuncs.curl(decompressRow(compressedCol, row), tileDims);
            }
        }

        if (gzipCol >= 0) {
            return ArrayFuncs.curl(decompressRow(gzipCol, row), tileDims);
        }

        if (uncompressedCol >= 0) {
            System.err.println("HERE!");

            byte[] data = (byte[]) row[uncompressedCol];
            ByteBuffer buf = ByteBuffer.wrap(data);

            try (ByteBufferInputStream bis = new ByteBufferInputStream(buf);
                    FitsInputStream in = new FitsInputStream(bis)) {
                Object array = Array.newInstance(imageType, tileDims);
                in.readArrayFully(array);
                return array;
            } catch (IOException e) {
                throw new FitsException(e.getMessage(), e);
            }
        }

        throw new FitsException("No data found for tile");
    }

    int[] getTileIndexes(final int[] pixelPositions) {
        final int n = pixelPositions.length;
        final int[] tileIndexes = new int[n];

        for (int i = 0; i < n; i++) {
            // Positions and tile dimensions are in image index order (ZNAXISn reversed). Table rows use FITS axis
            // order (NAXIS1 varies fastest), so map each image axis to the corresponding FITS axis index.
            tileIndexes[n - 1 - i] = pixelPositions[i] / getTileDim(i);
        }

        return tileIndexes;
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
    Object decompressRow(final int columnIndex, final Object[] row) throws FitsException {
        final byte[] compressedRowData = (byte[]) row[columnIndex];

        // Decompress the row into pixel values.
        final ByteBuffer compressed = ByteBuffer.wrap(compressedRowData);
        compressed.rewind();

        try {
            final Buffer tileBuffer = decompressIntoBuffer(row, compressed);
            if (hasData(tileBuffer)) {
                return tileBuffer.array();
            }
            throw new FitsException("No tile available at column " + columnIndex + ": (" + Arrays.deepToString(row) + ")");
        } catch (IllegalStateException illegalStateException) {
            // This can sometimes happen if the compressed data (or surrounding data) are of incorrect length. The
            // input is invalid in that case.
            LOGGER.severe(
                    "Unable to decompress row data from column " + columnIndex + ": (" + Arrays.deepToString(row) + ")");
            throw new FitsException(illegalStateException.getMessage(), illegalStateException);
        }
    }

    /**
     * Decompress the given ByteBuffer into a primitive class based Buffer.
     *
     * @param  row        The row array data.
     * @param  compressed The compressed data.
     *
     * @return            Buffer instance. Never null.
     */
    Buffer decompressIntoBuffer(final Object[] row, final ByteBuffer compressed) throws FitsException {
        final ElementType<Buffer> bufferElementType = getBaseType();
        final Buffer tileBuffer = bufferElementType.newBuffer(getTileSize());
        tileBuffer.rewind();
        final ICompressorControl compressorControl = getCompressorControl(getBaseType());
        final ICompressOption option = initCompressionOption(compressorControl.option());
        initRowOption(option, row);
        compressorControl.decompress(compressed, tileBuffer, option);

        tileBuffer.rewind();
        return tileBuffer;
    }

    ICompressorControl getCompressorControl(final ElementType<? extends Buffer> elementType) {
        return CompressorProvider.findCompressorControl(getQuantizAlgorithmName(), getCompressionAlgorithmName(),
                elementType.primitiveClass());
    }

    ICompressOption initCompressionOption(final ICompressOption option) throws FitsException {
        final ICompressParameters parameters = option.getCompressionParameters();
        if (parameters != null) {
            parameters.getValuesFromHeader(getHeader());
        }

        option.setTileHeight(getTileHeight()).setTileWidth(getTileWidth());

        return option;
    }

    ElementType<Buffer> getBaseType() {
        return ElementType.forClass(imageType);
    }

    /**
     * Ensure the Buffer has data that can be used. Tests can override.
     *
     * @param  buffer The buffer to check.
     *
     * @return        True if there is an array, even an empty one. False otherwise.
     */
    boolean hasData(final Buffer buffer) {
        return buffer.hasArray();
    }

    /**
     * Obtain the row for the given number. Tests can override this to alleviate the need to create an HDU.
     *
     * @param  positions     The corners of the desired tile.
     *
     * @return               Object array row.
     *
     * @throws FitsException If the row doesn't exist, or cannot be read.
     */
    Object[] getRow(final int[] positions) throws FitsException {
        final int[] tileIndexes = getTileIndexes(positions);
        final int rowNumber = getRowNumber(tileIndexes);
        if (rowNumber > compressedImageHDU.getNRows()) {
            throw new FitsException("No such row: " + rowNumber + " from " + compressedImageHDU.getNRows() + " rows");
        }
        return compressedImageHDU.getRow(rowNumber);
    }

    int getRowNumber(final int[] tileIndexes) throws FitsException {
        int offset = 0;
        final int[] tableDimensions = getTableDimensions();
        for (int i = 0; i < tableDimensions.length; i++) {
            if (i > 0) {
                offset += tileIndexes[i] * tableDimensions[i - 1];
            } else {
                offset += tileIndexes[i];
            }
        }
        return offset;
    }

    /**
     * Obtain the starting corner within the starting tile.
     *
     * @param  corners The pixel corners specified.
     *
     * @return         Multidimensional array of pixel corners
     */
    int[] getTileOffsets(final int[] corners) {
        final int ndim = getNumberOfDimensions();
        final int[] tileOffsets = new int[ndim];

        for (int i = 0; i < ndim; i++) {
            final int tileDim = getTileDim(i);
            final int pixelOffset = corners[i];
            if (tileDim <= 1 || pixelOffset % tileDim == 0) {
                tileOffsets[i] = 0;
            } else {
                final int currentTile = corners[i] / tileDim;
                final int lastTile = Math.max(0, currentTile - 1);

                // Account for the zeroth index by adding another tile dimension at the end.
                final int pixelsToEndOfLastTile = (lastTile * tileDim) + tileDim;
                final int tileOffset;
                if (pixelOffset < tileDim) {
                    tileOffset = pixelOffset;
                } else {
                    tileOffset = pixelOffset - pixelsToEndOfLastTile;
                }

                tileOffsets[i] = tileOffset;
            }
        }

        return tileOffsets;
    }

    @Override
    public Object getCompleteImage() throws ReadBoundsException, IOException {
        return compressedImageHDU.asImageHDU().getKernel();
    }

    void initRowOption(final ICompressOption option, final Object[] row) {
        final int zScaleColumnIndex = columnNames.indexOf(Compression.ZSCALE_COLUMN);
        final int zZeroColumnIndex = columnNames.indexOf(Compression.ZZERO_COLUMN);
        if (option instanceof QuantizeOption) {
            final double bScale = zScaleColumnIndex >= 0 ? ((double[]) row[zScaleColumnIndex])[0] : Double.NaN;
            ((QuantizeOption) option).setBScale(bScale);

            final double bZero = zZeroColumnIndex >= 0 ? ((double[]) row[zZeroColumnIndex])[0] : Double.NaN;
            ((QuantizeOption) option).setBZero(bZero);
        }
    }

    Header getHeader() {
        return compressedImageHDU.getHeader();
    }

    private String getQuantizAlgorithmName() {
        return getHeader().getStringValue(Compression.ZQUANTIZ);
    }

    private String getCompressionAlgorithmName() {
        return getHeader().getStringValue(Compression.ZCMPTYPE);
    }

    int getBlockSize() {
        final int axesLength = getNumberOfDimensions();
        for (int i = 0; i < axesLength; i++) {
            final int nextAxis = i + 1;
            final String zNameValue = getHeader().getStringValue(Compression.ZNAMEn.n(nextAxis));
            if (Compression.BLOCKSIZE.equals(zNameValue)) {
                return getHeader().getIntValue(Compression.ZVALn.n(nextAxis));
            }
        }

        return DEFAULT_BLOCK_SIZE;
    }

    @Override
    public int getNumberOfDimensions() {
        return dims.length;
    }

    private int getImageAxisLength(final int axis) {
        return dims[dims.length - axis];
    }

    int[] getTableDimensions() throws FitsException {
        final int n = getNumberOfDimensions();
        final int[] tableDimensions = new int[n];
        for (int i = 0; i < n; i++) {
            tableDimensions[i] = Double
                    .valueOf(Math
                            .ceil(Integer.valueOf(getImageAxisLength(i + 1)).doubleValue() / getTileDimensionLength(i + 1)))
                    .intValue();
        }

        return tableDimensions;
    }

    @Override
    public final Class<?> getImageType() {
        return imageType;
    }

    /**
     * Obtain the full image dimensions of the image that is represented by this compressed binary table.
     *
     * @return The image dimensions.
     */
    @Override
    public int[] getImageDimensions() {
        return Arrays.copyOf(dims, dims.length);
    }

    public final int getTileHeight() {
        return tileDims[0];
    }

    public final int getTileWidth() {
        return tileDims[1];
    }

    private int getTileDim(int dim) {
        int i = dim - dims.length + 2;
        return i < 0 ? 1 : tileDims[i];
    }

    private int getTileDimensionLength(final int dimension) throws FitsException {
        return getTileDim(dims.length - dimension);
    }

    private long getTileSize() {
        long tileSize = 1L;
        for (int i = 0; i < tileDims.length; i++) {
            tileSize *= tileDims[i];
        }

        return tileSize;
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
