/*
 ************************************************************************
 *******************  CANADIAN ASTRONOMY DATA CENTRE  *******************
 **************  CENTRE CANADIEN DE DONNÉES ASTRONOMIQUES  **************
 *
 *  (c) 2022.                            (c) 2022.
 *  Government of Canada                 Gouvernement du Canada
 *  National Research Council            Conseil national de recherches
 *  Ottawa, Canada, K1A 0R6              Ottawa, Canada, K1A 0R6
 *  All rights reserved                  Tous droits réservés
 *
 *  NRC disclaims any warranties,        Le CNRC dénie toute garantie
 *  expressed, implied, or               énoncée, implicite ou légale,
 *  statutory, of any kind with          de quelque nature que ce
 *  respect to the software,             soit, concernant le logiciel,
 *  including without limitation         y compris sans restriction
 *  any warranty of merchantability      toute garantie de valeur
 *  or fitness for a particular          marchande ou de pertinence
 *  purpose. NRC shall not be            pour un usage particulier.
 *  liable in any event for any          Le CNRC ne pourra en aucun cas
 *  damages, whether direct or           être tenu responsable de tout
 *  indirect, special or general,        dommage, direct ou indirect,
 *  consequential or incidental,         particulier ou général,
 *  arising from the use of the          accessoire ou fortuit, résultant
 *  software.  Neither the name          de l'utilisation du logiciel. Ni
 *  of the National Research             le nom du Conseil National de
 *  Council of Canada nor the            Recherches du Canada ni les noms
 *  names of its contributors may        de ses  participants ne peuvent
 *  be used to endorse or promote        être utilisés pour approuver ou
 *  products derived from this           promouvoir les produits dérivés
 *  software without specific prior      de ce logiciel sans autorisation
 *  written permission.                  préalable et particulière
 *                                       par écrit.
 *
 *  This file is part of the             Ce fichier fait partie du projet
 *  OpenCADC project.                    OpenCADC.
 *
 *  OpenCADC is free software:           OpenCADC est un logiciel libre ;
 *  you can redistribute it and/or       vous pouvez le redistribuer ou le
 *  modify it under the terms of         modifier suivant les termes de
 *  the GNU Affero General Public        la “GNU Affero General Public
 *  License as published by the          License” telle que publiée
 *  Free Software Foundation,            par la Free Software Foundation
 *  either version 3 of the              : soit la version 3 de cette
 *  License, or (at your option)         licence, soit (à votre gré)
 *  any later version.                   toute version ultérieure.
 *
 *  OpenCADC is distributed in the       OpenCADC est distribué
 *  hope that it will be useful,         dans l’espoir qu’il vous
 *  but WITHOUT ANY WARRANTY;            sera utile, mais SANS AUCUNE
 *  without even the implied             GARANTIE : sans même la garantie
 *  warranty of MERCHANTABILITY          implicite de COMMERCIALISABILITÉ
 *  or FITNESS FOR A PARTICULAR          ni d’ADÉQUATION À UN OBJECTIF
 *  PURPOSE.  See the GNU Affero         PARTICULIER. Consultez la Licence
 *  General Public License for           Générale Publique GNU Affero
 *  more details.                        pour plus de détails.
 *
 *  You should have received             Vous devriez avoir reçu une
 *  a copy of the GNU Affero             copie de la Licence Générale
 *  General Public License along         Publique GNU Affero avec
 *  with OpenCADC.  If not, see          OpenCADC ; si ce n’est
 *  <http://www.gnu.org/licenses/>.      pas le cas, consultez :
 *                                       <http://www.gnu.org/licenses/>.
 *
 *
 ************************************************************************
 */

package nom.tam.image.compression;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Array;
import java.nio.ByteBuffer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import nom.tam.fits.BinaryTable;

/*
 * #%L
 * nom.tam FITS library
 * %%
 * Copyright (C) 1996 - 2024 nom-tam-fits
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

import nom.tam.fits.Fits;
import nom.tam.fits.FitsException;
import nom.tam.fits.FitsFactory;
import nom.tam.fits.FitsUtil;
import nom.tam.fits.Header;
import nom.tam.fits.ImageHDU;
import nom.tam.fits.header.Compression;
import nom.tam.fits.header.Standard;
import nom.tam.image.StreamingTileImageData;
import nom.tam.image.compression.hdu.CompressedImageHDU;
import nom.tam.util.ArrayDataOutput;
import nom.tam.util.ByteBufferOutputStream;
import nom.tam.util.DefaultMethodsTest;
import nom.tam.util.FitsInputStream;
import nom.tam.util.FitsOutputStream;
import nom.tam.util.type.ElementType;

@SuppressWarnings({"javadoc", "deprecation"})
public class CompressedImageTilerTest {
    private static final Logger LOGGER = Logger.getLogger(CompressedImageTilerTest.class.getName());

    static {
        LOGGER.setLevel(Level.INFO);
    }

    private CompressedImageHDU makeCompressedHDU(Class<?> primitiveType, int[] imageSize, int[] tileSize, String algo) {
        if (ElementType.forClass(primitiveType).bitPix() == 0) {
            throw new FitsException(primitiveType.getClass().getName() + " is not a primitive number type");
        }

        ImageHDU imageHDU = (ImageHDU) Fits.makeHDU(Array.newInstance(primitiveType, imageSize));
        CompressedImageHDU compressed = CompressedImageHDU.fromImageHDU(imageHDU, tileSize);
        compressed.setCompressAlgorithm(algo);
        compressed.compress();
        return compressed;
    }

    private CompressedImageHDU makeCompressedHDU(Class<?> primitiveType, int[] imageSize, int[] tileSize) {
        return makeCompressedHDU(primitiveType, imageSize, tileSize, Compression.ZCMPTYPE_GZIP_1);
    }

    private CompressedImageHDU makeCompressedHDU(Class<?> primitiveType, int[] imageSize) {
        return makeCompressedHDU(primitiveType, imageSize, null);
    }

    private CompressedImageTiler makeTiler(Class<?> primitiveType, int[] imageSize, int[] tileSize) throws FitsException {
        return new CompressedImageTiler(makeCompressedHDU(primitiveType, imageSize, tileSize));
    }

    private CompressedImageTiler makeTiler(Class<?> primitiveType, int[] imageSize) throws FitsException {
        return makeTiler(primitiveType, imageSize, null);
    }

    @Test
    public void testCompressedImageTile() throws Exception {
        final File sourceFile = new File("src/test/resources/nom/tam/image/provided/m13real_rice.fits");
        final int[] cornerStarts = new int[] {10, 10};
        final int[] lengths = new int[] {20, 20};
        final int[] steps = new int[] {1, 2};

        final ByteArrayOutputStream bout = new ByteArrayOutputStream();
        try (final Fits sourceFits = new Fits(sourceFile, true);
                final FitsOutputStream fitsOutputStream = new FitsOutputStream(bout);
                final Fits outputFits = new Fits()) {
            final CompressedImageHDU compressedImageHDU = (CompressedImageHDU) sourceFits.getHDU(1);

            // Adjust the Header.
            final Header compressedImageHDUHeader = compressedImageHDU.getHeader();

            // Copy the header
            final Header cutoutHeader = new Header();
            compressedImageHDUHeader.iterator().forEachRemaining(cutoutHeader::addLine);

            cutoutHeader.addValue(Standard.NAXISn.n(1), 5);
            cutoutHeader.addValue(Standard.NAXISn.n(2), 10);
            cutoutHeader.addValue(Standard.PCOUNT, 0);
            cutoutHeader.addValue(Standard.GCOUNT, 1);
            cutoutHeader.setSimple(true);

            final CompressedImageTiler compressedImageTiler = new CompressedImageTiler(compressedImageHDU);
            final StreamingTileImageData streamingTileImageData = new StreamingTileImageData(cutoutHeader,
                    compressedImageTiler, cornerStarts, lengths, steps);
            final ImageHDU cutoutImageHDU = new ImageHDU(cutoutHeader, streamingTileImageData);

            outputFits.addHDU(cutoutImageHDU);
            outputFits.write(fitsOutputStream);
        }

        try (final FitsInputStream fitsInputStream = new FitsInputStream(new ByteArrayInputStream(bout.toByteArray()));
                final Fits testFits = new Fits(fitsInputStream)) {
            final ImageHDU imageHDU = (ImageHDU) testFits.readHDU();
            Assertions.assertArrayEquals(new int[] {10, 5}, imageHDU.getAxes());
        }
    }

    @Test
    public void testCompressedImage() throws Exception {
        final File sourceFile = new File("src/test/resources/nom/tam/image/provided/m13real_rice.fits");

        try (final Fits sourceFits = new Fits(sourceFile, true)) {

            final CompressedImageHDU cfitsioTable = (CompressedImageHDU) sourceFits.getHDU(1);
            final ElementType<?> elementType = ElementType
                    .forBitpix(cfitsioTable.getHeader().getIntValue(Compression.ZBITPIX));
            final CompressedImageTiler testSubject = new CompressedImageTiler(cfitsioTable);

            ByteArrayOutputStream bout = new ByteArrayOutputStream();

            final int[] cornerStarts = new int[] {10, 10};
            final int[] lengths = new int[] {20, 20};
            final int[] steps = new int[] {1, 1};

            try (FitsOutputStream out = new FitsOutputStream(bout)) {
                testSubject.getTile(out, cornerStarts, lengths, steps);
                out.flush();
            }

            byte[] data = bout.toByteArray();
            Assertions.assertEquals((lengths[0] * lengths[1] * elementType.size()), data.length);

            Assertions.assertArrayEquals((float[][]) cfitsioTable.asImageHDU().getData().getData(),
                    (float[][]) testSubject.getCompleteImage());

            bout = new ByteArrayOutputStream();

            try (FitsOutputStream out = new FitsOutputStream(bout)) {
                testSubject.getTile(out, cornerStarts, lengths);
                out.flush();
            }

            data = bout.toByteArray();
            Assertions.assertEquals((lengths[0] * lengths[1] * elementType.size()), data.length);
        }
    }

    @Test
    public void testGetCompleteImageFail() throws Exception {
        final File sourceFile = new File("src/test/resources/nom/tam/image/provided/m13real_rice.fits");
        try (final Fits sourceFits = new Fits(sourceFile, true)) {

            final CompressedImageHDU compressedImageHDUFromFile = ((CompressedImageHDU) sourceFits.getHDU(1));
            final CompressedImageHDU compressedImageHDU = new CompressedImageHDU(compressedImageHDUFromFile.getHeader(),
                    compressedImageHDUFromFile.getData()) {
                @Override
                public ImageHDU asImageHDU() throws FitsException {
                    throw new FitsException("Simulated FitsException");
                }
            };

            final CompressedImageTiler testSubject = new CompressedImageTiler(compressedImageHDU);

            Assertions.assertThrows(FitsException.class, () -> testSubject.getCompleteImage());
        }
    }

    @Test
    public void testGetTileFail() throws Exception {
        final File sourceFile = new File("src/test/resources/nom/tam/image/provided/m13real_rice.fits");
        try (final Fits sourceFits = new Fits(sourceFile, true)) {

            final CompressedImageHDU compressedImageHDU = (CompressedImageHDU) sourceFits.getHDU(1);
            final CompressedImageTiler testSubject = new CompressedImageTiler(compressedImageHDU) {
                @Override
                public void writeTile(ArrayDataOutput output, int[] corners, int[] lengths, int[] steps)
                        throws FitsException {
                    throw new FitsException("Test error");
                }
            };

            try (final ArrayDataOutput arrayDataOutput = new DefaultMethodsTest.DefaultOutput()) {
                Assertions.assertThrows(FitsException.class,
                        () -> testSubject.getTile(arrayDataOutput, new int[2], new int[2]));
            }

            try (final ArrayDataOutput arrayDataOutput = new DefaultMethodsTest.DefaultOutput()) {
                Assertions.assertThrows(FitsException.class,
                        () -> testSubject.getTile(arrayDataOutput, new int[2], new int[2], new int[2]));
            }
        }
    }

    @Test
    public void testInitIgnoresMissingColumnType() throws Exception {
        final File sourceFile = new File("src/test/resources/nom/tam/image/provided/m13_rice.fits");
        try (final Fits sourceFits = new Fits(sourceFile, true)) {
            final CompressedImageHDU compressedImageHDU = (CompressedImageHDU) sourceFits.getHDU(1);
            compressedImageHDU.getHeader().deleteKey(Standard.TTYPEn.n(1));
            final CompressedImageTiler testSubject = new CompressedImageTiler(compressedImageHDU);
            Assertions.assertNotNull(testSubject);
        }
    }

    @Test
    public void testIncrementPositionMultiDimensional() {
        final int[] start = new int[] {0, 0, 0};
        final int[] current = new int[] {0, 0, 0};
        final int[] lengths = new int[] {2, 2, 2};
        final int[] steps = new int[] {1, 1, 1};

        Assertions.assertTrue(CompressedImageTiler.incrementPosition(start, current, lengths, steps));
        Assertions.assertArrayEquals(new int[] {0, 1, 0}, current);

        Assertions.assertTrue(CompressedImageTiler.incrementPosition(start, current, lengths, steps));
        Assertions.assertArrayEquals(new int[] {1, 0, 0}, current);
    }

    @Test
    public void testGetTileOffsetsForRowWiseTiling() {
        final CompressedImageTiler testSubject = makeTiler(int.class, new int[] {1, 2112});
        final int[] offsets = testSubject.getTileRemainder(new int[] {1115, 523});
        Assertions.assertEquals(0, offsets[0], "row-wise tile offset along axis 2");
        Assertions.assertEquals(523, offsets[1]);
    }

    @Test
    public void testGetTileRejectsNegativeLength() throws Exception {
        final CompressedImageTiler testSubject = makeTiler(int.class, new int[] {100, 100});

        try (final ArrayDataOutput output = new FitsOutputStream(new ByteArrayOutputStream())) {
            Assertions.assertThrows(FitsException.class,
                    () -> testSubject.getTile(output, new int[] {0, 0}, new int[] {10, -1}, new int[] {1, 1}));
        }
    }

    @Test
    public void testGetTileOffsetsOnTileBoundary() {
        final CompressedImageTiler testSubject = makeTiler(int.class, new int[] {100, 100});

        Assertions.assertArrayEquals(new int[] {0, 0}, testSubject.getTileRemainder(new int[] {100, 200}));
    }

    @Test
    public void testGetTileSkipsInvalidSegment() throws Exception {
        final CompressedImageTiler testSubject = makeTiler(short.class, new int[] {10, 10});

        final ByteArrayOutputStream outputByteStream = new ByteArrayOutputStream();
        try (final ArrayDataOutput output = new FitsOutputStream(outputByteStream)) {
            testSubject.getTile(output, new int[] {10, 10}, new int[] {2, 2}, new int[] {1, 1});
        }

        Assertions.assertEquals(0, outputByteStream.size());
    }

    @Test
    public void testGetTileAppliesStepOffsetAcrossTiles() throws Exception {
        final CompressedImageTiler testSubject = makeTiler(short.class, new int[] {100, 100}, new int[] {10, 10});

        final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();

        try (final ArrayDataOutput arrayDataOutput = new FitsOutputStream(byteArrayOutputStream)) {
            testSubject.getTile(arrayDataOutput, new int[] {0, 0}, new int[] {1, 13}, new int[] {1, 3});
            arrayDataOutput.flush();
        }

        Assertions.assertEquals(5 * ElementType.SHORT.size(), byteArrayOutputStream.size());
    }

    @Test
    public void testDecompressIntoBufferLoadsRiceParametersFromHeader() throws Exception {
        final File sourceFile = new File("src/test/resources/nom/tam/image/provided/m13_rice.fits");
        try (final Fits sourceFits = new Fits(sourceFile, true)) {
            final CompressedImageHDU compressedImageHDU = (CompressedImageHDU) sourceFits.getHDU(1);
            final CompressedImageTiler testSubject = new CompressedImageTiler(compressedImageHDU);
            final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();

            try (final ArrayDataOutput arrayDataOutput = new FitsOutputStream(byteArrayOutputStream)) {
                testSubject.getTile(arrayDataOutput, new int[] {0, 0}, new int[] {5, 5});
                arrayDataOutput.flush();
            }

            Assertions.assertEquals(5 * 5 * ElementType.SHORT.size(), byteArrayOutputStream.size());
        }
    }

    @Test
    public void testM13RealRice() throws Exception {
        final File sourceFile = new File("src/test/resources/nom/tam/image/provided/m13real_rice.fits");

        try (final Fits sourceFits = new Fits(sourceFile, true)) {
            final CompressedImageHDU compressedImageHDU = (CompressedImageHDU) sourceFits.getHDU(1);
            final Header compressedHeader = compressedImageHDU.getHeader();
            final ElementType<?> elementType = ElementType.forBitpix(compressedHeader.getIntValue(Compression.ZBITPIX));

            // [100:200, 100:200]
            final int[] cornerStarts = new int[] {100, 100};
            final int[] lengths = new int[] {100, 100};
            final int[] steps = new int[] {1, 1};

            final CompressedImageTiler testSubject = new CompressedImageTiler(compressedImageHDU);
            final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();

            try (final ArrayDataOutput arrayDataOutput = new FitsOutputStream(byteArrayOutputStream)) {
                testSubject.getTile(arrayDataOutput, cornerStarts, lengths, steps);
                Assertions.assertEquals(lengths[0] * lengths[1] * elementType.size(),
                        byteArrayOutputStream.toByteArray().length);
                final long expected = (long) lengths[0] * lengths[1] * elementType.size();
                FitsUtil.pad(arrayDataOutput, expected);
                arrayDataOutput.flush();
            }

            final File target = File.createTempFile("m13real_rice_test", ".fits");
            if (target.exists()) {
                Assertions.assertTrue(target.delete());
            }

            final ImageHDU imageHDU = compressedImageHDU.asImageHDU();
            final Header header = imageHDU.getHeader();
            header.setSimple(true);
            header.setNaxes(2);
            header.setNaxis(1, lengths[1]);
            header.setNaxis(2, lengths[0]);
            header.findCard("CRPIX1").setValue(51.5D);
            header.findCard("CRPIX2").setValue(51.5D);
            header.deleteKey("CHECKSUM");
            header.deleteKey("DATASUM");
            header.deleteKey("TFIELDS");
            final ImageHDU hdu = (ImageHDU) FitsFactory.hduFactory(header);

            try (FitsInputStream in = new FitsInputStream(new ByteArrayInputStream(byteArrayOutputStream.toByteArray()))) {
                hdu.getData().read(in);
            }

            try (Fits fits = new Fits()) {
                fits.addHDU(hdu);
                fits.write(target);
            }
        }
    }

    @Test
    public void testGetGZIPTileData() throws Exception {
        CompressedImageHDU cHDU = makeCompressedHDU(float.class, new int[] {12, 4}, new int[] {4, 12});

        float[][] data = new float[12][4];

        int cCol = cHDU.findColumn(Compression.COMPRESSED_DATA_COLUMN);

        BinaryTable tab = cHDU.getData();
        tab.getDescriptor(cCol).name(Compression.GZIP_COMPRESSED_DATA_COLUMN);

        final CompressedImageTiler testSubject = new CompressedImageTiler(cHDU);

        final Object multiDimensionalArray = testSubject.getMultidimTile(new int[] {0, 0}, new int[] {12, 4});
        Assertions.assertArrayEquals(data, (float[][]) multiDimensionalArray);
    }

    @Test
    public void testGetUncompressedTileData() throws Exception {
        CompressedImageHDU cHDU = makeCompressedHDU(float.class, new int[] {12, 4}, new int[] {4, 12});

        float[][] data = new float[12][4];
        for (int i = 0; i < data.length; i++)
            for (int j = 0; j < data[i].length; j++)
                data[i][j] = i + j;

        byte[] bytes = new byte[Float.BYTES * data.length * data[0].length];
        ByteBuffer buf = ByteBuffer.wrap(bytes);

        try (ByteBufferOutputStream out = new ByteBufferOutputStream(buf);
                FitsOutputStream fout = new FitsOutputStream(out)) {
            fout.writeArray(data);
        }

        cHDU.deleteColumnsIndexZero(0, cHDU.getNCols());

        int uCol = cHDU.addColumn(new byte[][] {bytes}) - 1;

        BinaryTable tab = cHDU.getData();
        tab.getDescriptor(uCol).name(Compression.UNCOMPRESSED_DATA_COLUMN);

        final CompressedImageTiler testSubject = new CompressedImageTiler(cHDU);

        final float[][] recovered = (float[][]) testSubject.getMultidimTile(new int[] {0, 0}, new int[] {12, 4});

        Assertions.assertEquals(data.length, recovered.length);
        Assertions.assertEquals(data[0].length, recovered[0].length);
        Assertions.assertArrayEquals(data, recovered);
    }

    @Test
    public void testGetTileError() throws Exception {
        final CompressedImageTiler testSubject = makeTiler(int.class, new int[] {1, 2, 4});

        Assertions.assertThrows(FitsException.class, () -> testSubject.getTile(new int[] {1, 1}, new int[0], new int[0]));
        Assertions.assertThrows(FitsException.class,
                () -> testSubject.getTile(new int[] {1, 1, 3}, new int[0], new int[0]));
        Assertions.assertThrows(FitsException.class,
                () -> testSubject.getTile(new int[] {1, 1, 3}, new int[] {2, 2, 2}, new int[0]));
        Assertions.assertThrows(ArrayIndexOutOfBoundsException.class,
                () -> testSubject.getTile(new int[] {1, 1, 3}, new int[] {2, 2, 2}, new int[] {1, 1, 1}));

        try (final ArrayDataOutput output = new FitsOutputStream(new ByteArrayOutputStream())) {
            Assertions.assertThrows(FitsException.class,
                    () -> testSubject.getTile(output, new int[] {-1, 1, 3}, new int[] {2, 2, 2}, new int[] {1, 1, 1}));
        }

        try (final ArrayDataOutput output = new FitsOutputStream(new ByteArrayOutputStream())) {
            Assertions.assertThrows(ArrayIndexOutOfBoundsException.class,
                    () -> testSubject.getTile(output, new int[] {1, 1, 3}, new int[] {2, 2, 2}, new int[] {1, 1, 1}));
        }
    }

    @Test
    public void testGetTileIndexesAndRowNumber() throws Exception {
        final CompressedImageTiler testSubject = new CompressedImageTiler(
                makeCompressedHDU(int.class, new int[] {100, 100}, new int[] {20, 20}));

        // Image positions are [axis2, axis1]; tile dimensions are [ZTILE2, ZTILE1].
        Assertions.assertEquals(5, testSubject.getTileRowIndex(new int[] {21, 19}));

        // Row-wise tiling (ZTILE2 = 1): table row tracks the image row (axis 2).
        final CompressedImageTiler rowWiseTiler = new CompressedImageTiler(
                makeCompressedHDU(int.class, new int[] {12, 464}));

        Assertions.assertEquals(11, rowWiseTiler.getTileRowIndex(new int[] {11, 463}));
        Assertions.assertEquals(-1, rowWiseTiler.getTileRowIndex(new int[] {13, 0}));
        Assertions.assertEquals(-1, rowWiseTiler.getTileRowIndex(new int[] {-2, 0}));
    }

    @Test
    public void testCutoutPixelValuesAsymmetricCorner() throws Exception {
        final File sourceFile = new File("src/test/resources/nom/tam/image/provided/m13_rice.fits");

        try (final Fits sourceFits = new Fits(sourceFile, true)) {
            final CompressedImageHDU compressedImageHDU = (CompressedImageHDU) sourceFits.getHDU(1);
            final short[][] full = (short[][]) compressedImageHDU.asImageHDU().getData().getData();
            final CompressedImageTiler testSubject = new CompressedImageTiler(compressedImageHDU);

            final int[] corners = new int[] {10, 15};
            final int[] lengths = new int[] {5, 7};
            final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();

            try (final ArrayDataOutput arrayDataOutput = new FitsOutputStream(byteArrayOutputStream)) {
                testSubject.getTile(arrayDataOutput, corners, lengths);
                arrayDataOutput.flush();
            }

            final short[] cutout = new short[lengths[0] * lengths[1]];
            java.nio.ByteBuffer.wrap(byteArrayOutputStream.toByteArray()).asShortBuffer().get(cutout);

            int index = 0;
            for (int axis0 = 0; axis0 < lengths[0]; axis0++) {
                for (int axis1 = 0; axis1 < lengths[1]; axis1++) {
                    Assertions.assertEquals(full[corners[0] + axis0][corners[1] + axis1], cutout[index++],
                            "pixel differed at cutout index " + (index - 1));
                }
            }
        }
    }

    @Test
    public void testGetBaseType() {
        Assertions.assertThrows(FitsException.class, () -> makeTiler(String.class, new int[2]));

        CompressedImageTiler testSubject = makeTiler(int.class, new int[2]);
        Assertions.assertEquals(ElementType.forBitpix(32).type(), testSubject.getBufferType().type());
    }

    @Test
    public void testGetTileOutArray() throws Exception {
        final File sourceFile = new File("src/test/resources/nom/tam/image/provided/m13real_rice.fits");
        try (final Fits sourceFits = new Fits(sourceFile, true);
                final ArrayDataOutput output = new FitsOutputStream(new ByteArrayOutputStream())) {

            final CompressedImageHDU compressedImageHDUFromFile = ((CompressedImageHDU) sourceFits.getHDU(1));
            final CompressedImageHDU compressedImageHDU = new CompressedImageHDU(compressedImageHDUFromFile.getHeader(),
                    compressedImageHDUFromFile.getData());
            final CompressedImageTiler testSubject = new CompressedImageTiler(compressedImageHDU);

            Assertions.assertThrows(FitsException.class,
                    () -> testSubject.getTile(output, new int[] {2, 2}, new int[] {4}));
        }
    }

    @Test
    public void testStreamTileNonValidSegment() throws Exception {
        final CompressedImageTiler testSubject = makeTiler(int.class, new int[] {100, 100}, new int[] {10, 10});
        final ByteArrayOutputStream outputByteStream = new ByteArrayOutputStream();
        try (final ArrayDataOutput output = new FitsOutputStream(outputByteStream)) {
            testSubject.getTile(output, new int[] {91, 9}, new int[] {2, 2}, new int[] {1, 1});
        }
    }

    @Test
    public void testValidSegment() {
        Assertions.assertFalse(CompressedImageTiler.isValidSegment(-2, 1, 8));
        Assertions.assertFalse(CompressedImageTiler.isValidSegment(8, 1, 6));
        Assertions.assertTrue(CompressedImageTiler.isValidSegment(2, 1, 10));
    }

    @Test
    public void testFZStep() throws Exception {
        final File sourceFile = new File("src/test/resources/nom/tam/image/provided/m13real_rice.fits");

        try (final Fits sourceFits = new Fits(sourceFile, true)) {
            final CompressedImageHDU compressedImageHDU = (CompressedImageHDU) sourceFits.getHDU(1);
            final Header compressedHeader = compressedImageHDU.getHeader();
            final ElementType<?> bufferElementType = ElementType
                    .forBitpix(compressedHeader.getIntValue(Compression.ZBITPIX));

            // [10:69:2, 10:49:2]
            final int[] cornerStarts = new int[] {10, 10};
            final int[] lengths = new int[] {40, 60};
            final int[] steps = new int[] {2, 2};
            final CompressedImageTiler testSubject = new CompressedImageTiler(compressedImageHDU);
            final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();

            try (final ArrayDataOutput arrayDataOutput = new FitsOutputStream(byteArrayOutputStream)) {
                final long expected = ((long) (lengths[0] / steps[0]) * (lengths[1] / steps[1])) * bufferElementType.size();
                testSubject.getTile(arrayDataOutput, cornerStarts, lengths, steps);
                Assertions.assertEquals(expected, byteArrayOutputStream.toByteArray().length);
                FitsUtil.pad(arrayDataOutput, expected);
                arrayDataOutput.flush();
            }

            try (final Fits fits = new Fits()) {
                final File target = File.createTempFile("m13real_rice_test_step", ".fits");
                if (target.exists()) {
                    Assertions.assertTrue(target.delete());
                }

                final ImageHDU imageHDU = compressedImageHDU.asImageHDU();
                final Header header = imageHDU.getHeader();
                header.setSimple(true);
                header.setNaxes(2);
                header.setNaxis(1, lengths[1] / steps[1]);
                header.setNaxis(2, lengths[0] / steps[0]);
                header.findCard("CRPIX1").setValue(7.125e+01D);
                header.findCard("CRPIX2").setValue(7.125e+01D);
                header.deleteKey("CHECKSUM");
                header.deleteKey("DATASUM");
                header.deleteKey("TFIELDS");
                final ImageHDU hdu = (ImageHDU) FitsFactory.hduFactory(header);

                try (FitsInputStream in = new FitsInputStream(
                        new ByteArrayInputStream(byteArrayOutputStream.toByteArray()))) {
                    hdu.getData().read(in);
                    fits.addHDU(hdu);
                    fits.write(target);
                }
                fits.close();

                final ImageHDU resultImageHDU = (ImageHDU) fits.getHDU(0);
                Assertions.assertEquals(hdu.getData(), resultImageHDU.getData());
            }
        }

    }

    @Test
    public void testGetImageAxes() throws Exception {
        final File sourceFile = new File("src/test/resources/nom/tam/image/provided/m13real_rice.fits");
        try (final Fits sourceFits = new Fits(sourceFile, true)) {
            final CompressedImageHDU compressedImageHDU = (CompressedImageHDU) sourceFits.getHDU(1);

            Assertions.assertArrayEquals(new int[] {300, 300}, compressedImageHDU.getImageAxes());

            compressedImageHDU.getHeader().findCard(Compression.ZNAXIS).setValue(0);
            Assertions.assertNull(compressedImageHDU.getImageAxes());

            compressedImageHDU.getHeader().findCard(Compression.ZNAXIS).setValue(-1);
            Assertions.assertThrows(FitsException.class, () -> compressedImageHDU.getImageAxes());

            compressedImageHDU.getHeader().findCard(Compression.ZNAXIS).setValue(CompressedImageHDU.MAX_NAXIS_ALLOWED + 1);
            Assertions.assertThrows(FitsException.class, () -> compressedImageHDU.getImageAxes());
        }
    }
}
