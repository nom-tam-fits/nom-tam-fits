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

package nom.tam.image.compression;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import nom.tam.fits.FitsFactory;
import nom.tam.fits.ReadBoundsException;

/**
 * (<i>for internal use</i>) Request-scoped cache of decompressed FITS image tiles, keyed by compressed BINTABLE row
 * index. Used by {@link CompressedImageTiler} while streaming a cutout so each compression tile is decompressed at most
 * once per streaming cutout ({@link CompressedImageTiler#getTile(Object, int[], int[], int[])}), with bounded footprint via
 * row-wise clearing or stripe eviction along the slow image axis.
 */
final class DecompressedTileCache {

    private static final class Entry {
        private final Object tile;
        private final int slowTileIndex;
        private final long byteSize;

        private Entry(final Object tile, final int slowTileIndex, final long byteSize) {
            this.tile = tile;
            this.slowTileIndex = slowTileIndex;
            this.byteSize = byteSize;
        }
    }

    private final Map<Integer, Entry> tiles = new HashMap<>();

    private long cachedBytes;

    Object get(final int rowNumber) {
        final Entry entry = tiles.get(rowNumber);
        return entry == null ? null : entry.tile;
    }

    void put(final int rowNumber, final Object tile, final int slowTileIndex, final long byteSize)
            throws ReadBoundsException {
        if (tiles.containsKey(rowNumber)) {
            return;
        }
        final long max = FitsFactory.getReadBounds();
        final long next = cachedBytes + byteSize;
        if (next > max) {
            throw new ReadBoundsException("Decompressed tile cache size (" + next + ") exceeds max. loadable size ("
                    + max + "). Narrow the cutout or increase the read size limit via FitsFactory.setReadBounds(long).");
        }
        tiles.put(rowNumber, new Entry(tile, slowTileIndex, byteSize));
        cachedBytes = next;
    }

    /**
     * Clears the cache (row-wise tiling: each compression table row maps to one image row).
     */
    void clear() {
        tiles.clear();
        cachedBytes = 0;
    }

    /**
     * Drops tiles whose slow-axis compression index lies entirely before the stripe that contains {@code slowPixelPos}.
     *
     * @param slowPixelPos       current pixel index on the slow image axis (image index 0)
     * @param slowTilePixelSize  {@code tileDimensions[0]}
     */
    void evictSlowTilesBehind(final int slowPixelPos, final int slowTilePixelSize) {
        if (slowTilePixelSize <= 0) {
            return;
        }
        final int minimumSlowTileIndexToKeep = slowPixelPos / slowTilePixelSize;
        final Iterator<Map.Entry<Integer, Entry>> iterator = tiles.entrySet().iterator();
        while (iterator.hasNext()) {
            final Entry entry = iterator.next().getValue();
            if (entry.slowTileIndex < minimumSlowTileIndexToKeep) {
                cachedBytes -= entry.byteSize;
                iterator.remove();
            }
        }
    }
}
