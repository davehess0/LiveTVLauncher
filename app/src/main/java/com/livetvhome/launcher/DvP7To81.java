package com.livetvhome.launcher;

/**
 * Turns Dolby Vision profile 7 video into profile 8.1 on the fly, one frame at a time, for devices whose
 * Dolby Vision decoder only handles profile 8 (Google TV / Chromecast, Fire TV, onn and other Amlogic or
 * MediaTek boxes). It is what dovi_tool's "convert mode 2" does, and what Kodi does on Android:
 *  - the enhancement layer (EL, HEVC NAL type 63) is dropped: these decoders can't use it, and the HDR10
 *    base layer is a complete picture on its own;
 *  - each Dolby Vision RPU (NAL type 62) is rewritten: marked as having no EL ("disable_residual_flag"),
 *    its EL (NLQ) parameters removed, and its colour conversion set to the profile 8.1 values. On FEL
 *    discs the base-layer mapping curves are also set to no-op (they were made for base + EL together);
 *    MEL discs keep theirs. The scene-by-scene brightness
 *    metadata (L1 / L2 / L6 / ... blocks) is kept bit for bit, so the TV still does its Dolby Vision mapping.
 *
 * Works on one access unit in Annex B form (00 00 00 01 start codes), as ExoPlayer hands it to the decoder.
 * Anything it doesn't understand is passed through unchanged. No Android classes: testable on a desktop.
 */
final class DvP7To81 {
    private DvP7To81() {}

    /** Running totals for the log. */
    static final class Stats {
        long frames, rpusConverted, rpusFailed, felRpus, elNalsDropped, elBytesDropped;
        String firstFailure;
    }

    private static final int NAL_RPU = 62, NAL_EL = 63;

    /**
     * Rewrites one access unit: EL NALs dropped, RPUs converted to profile 8.1. With {@code dropRpu} the
     * RPUs are dropped too (for a plain HEVC decoder playing the base layer). Returns the new access unit,
     * or null when nothing in it needed changing.
     */
    static byte[] convertAccessUnit(byte[] in, int len, boolean dropRpu, Stats st) {
        st.frames++;
        // Quick check: any NAL of type 62 / 63 at all?
        boolean any = false;
        for (int i = 0; i + 3 < len; i++)
            if (in[i] == 0 && in[i + 1] == 0 && in[i + 2] == 1) {
                int t = (in[i + 3] >> 1) & 0x3F;
                if (t == NAL_RPU || t == NAL_EL) { any = true; break; }
            }
        if (!any) return null;

        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(len);
        int start = nextStart(in, 0, len);
        if (start < 0) return null;
        if (start > 0) {
            // Bytes before the first start code (shouldn't happen): keep them.
            out.write(in, 0, start);
        }
        while (start >= 0) {
            int nal = start + 3;                      // first byte of the NAL header
            int next = nextStart(in, nal, len);
            int end = next < 0 ? len : next;
            while (end > nal && in[end - 1] == 0) end--; // trailing zeros belong to the next start code
            if (end - nal >= 2) {
                int type = (in[nal] >> 1) & 0x3F;
                if (type == NAL_EL) {
                    st.elNalsDropped++;
                    st.elBytesDropped += end - nal;
                } else if (type == NAL_RPU) {
                    if (!dropRpu) {
                        byte[] conv = null;
                        try {
                            conv = convertRpuNal(in, nal, end - nal, st);
                        } catch (RuntimeException e) {
                            if (st.firstFailure == null) st.firstFailure = e.getClass().getSimpleName() + ": " + e.getMessage();
                        }
                        if (conv != null) {
                            st.rpusConverted++;
                            writeNal(out, conv, 0, conv.length);
                        } else {
                            st.rpusFailed++;
                            writeNal(out, in, nal, end - nal);
                        }
                    }
                } else {
                    writeNal(out, in, nal, end - nal);
                }
            }
            start = next;
        }
        return out.toByteArray();
    }

    /** Position of the next 00 00 01 at or after {@code from} (a 4-byte start code's leading 00 is trimmed by the caller). */
    private static int nextStart(byte[] b, int from, int len) {
        for (int i = from; i + 2 < len; i++)
            if (b[i] == 0 && b[i + 1] == 0 && b[i + 2] == 1) return i;
        return -1;
    }

    private static void writeNal(java.io.ByteArrayOutputStream out, byte[] b, int off, int n) {
        out.write(0); out.write(0); out.write(0); out.write(1);
        out.write(b, off, n);
    }

    // ---- RPU ----

    /** P8.1 colour conversion (BT.2020, 10-bit limited range), as dovi_tool sets it. */
    private static final int[] P81_YCC_TO_RGB = {9574, 0, 13802, 9574, -1540, -5348, 9574, 17610, 0};
    private static final long[] P81_YCC_TO_RGB_OFFSET = {16777216L, 134217728L, 134217728L};
    private static final int[] P81_RGB_TO_LMS = {7222, 8771, 390, 2654, 12430, 1300, 0, 422, 15962};

    /**
     * One RPU NAL (header 7C 01 + payload, with emulation prevention bytes) in, the profile 8.1 RPU NAL out
     * (dovi_tool's "mode 2"). Throws when the RPU isn't one it can convert (the caller then keeps the original).
     */
    static byte[] convertRpuNal(byte[] nal, int off, int n, Stats st) {
        if (n < 8 || (nal[off] & 0xFF) != 0x7C || (nal[off + 1] & 0xFF) != 0x01)
            throw new IllegalArgumentException("not an RPU NAL");
        byte[] rbsp = unescape(nal, off + 2, n - 2);
        int end = rbsp.length;
        while (end > 0 && rbsp[end - 1] == 0) end--;
        if (end < 7 || (rbsp[end - 1] & 0xFF) != 0x80) throw new IllegalArgumentException("no RBSP trailing byte");
        if ((rbsp[0] & 0xFF) != 0x19) throw new IllegalArgumentException("RPU prefix " + (rbsp[0] & 0xFF));
        int crcAt = end - 5;
        long crcIn = ((rbsp[crcAt] & 0xFFL) << 24) | ((rbsp[crcAt + 1] & 0xFFL) << 16)
                | ((rbsp[crcAt + 2] & 0xFFL) << 8) | (rbsp[crcAt + 3] & 0xFFL);
        if (crc32(rbsp, 1, crcAt) != crcIn) throw new IllegalArgumentException("CRC mismatch");

        BitReader r = new BitReader(rbsp, 8, crcAt * 8L);
        BitWriter w = new BitWriter(rbsp.length);
        w.bits(8, 0x19);

        // rpu_data_header
        int rpuType = r.bits(6); w.bits(6, rpuType);
        int rpuFormat = r.bits(11); w.bits(11, rpuFormat);
        if (rpuType != 2) throw new IllegalArgumentException("rpu_type " + rpuType);
        w.bits(4, r.bits(4)); // vdr_rpu_profile
        w.bits(4, r.bits(4)); // vdr_rpu_level
        boolean seqInfo = r.flag(); w.flag(seqInfo);
        if (!seqInfo) throw new IllegalArgumentException("no sequence info");
        w.flag(r.flag()); // chroma_resampling_explicit_filter_flag
        int coefType = r.bits(2); w.bits(2, coefType);
        if (coefType != 0) throw new IllegalArgumentException("coefficient_data_type " + coefType);
        int denom = (int) r.ue(); w.ue(denom); // coefficient_log2_denom
        if (denom > 32) throw new IllegalArgumentException("coefficient_log2_denom " + denom);
        w.bits(2, r.bits(2)); // vdr_rpu_normalized_idc
        w.flag(r.flag());     // bl_video_full_range_flag
        if ((rpuFormat & 0x700) != 0) throw new IllegalArgumentException("rpu_format " + rpuFormat);
        int blDepth = (int) r.ue() + 8; w.ue(blDepth - 8);
        long elDepthField = r.ue(); w.ue(elDepthField); // low 8 bits: el_bit_depth_minus8 (high: ext_mapping_idc)
        int elDepth = (int) (elDepthField & 0xFF) + 8;
        w.ue(r.ue());          // vdr_bit_depth_minus8
        w.flag(r.flag());      // spatial_resampling_filter_flag
        w.bits(3, r.bits(3));  // reserved_zero_3bits
        r.flag(); w.flag(false); // el_spatial_resampling_filter_flag: no EL any more
        boolean disableResidual = r.flag(); w.flag(true); // disable_residual_flag: no EL any more
        if (blDepth > 16 || elDepth > 16) throw new IllegalArgumentException("bit depth " + blDepth + "/" + elDepth);

        boolean dmPresent = r.flag(); w.flag(dmPresent);
        boolean usePrev = r.flag(); w.flag(usePrev);
        if (usePrev) {
            w.ue(r.ue()); // prev_vdr_rpu_id: the decoder reuses the previous (already converted) mapping
        } else {
            // Read the whole mapping first: whether this is a FEL or MEL frame is only known from the NLQ
            // parameters at its end, and that decides which curves to write.
            w.ue(r.ue()); // vdr_rpu_id
            w.ue(r.ue()); // mapping_color_space
            w.ue(r.ue()); // mapping_chroma_format_idc
            int[] pieces = new int[3];
            long pivotsFrom = r.pos();
            for (int cmp = 0; cmp < 3; cmp++) {
                int pivots = (int) r.ue() + 2;
                if (pivots > 9) throw new IllegalArgumentException("num_pivots " + pivots);
                pieces[cmp] = pivots - 1;
                for (int i = 0; i < pivots; i++) r.bits(blDepth);
            }
            long pivotsTo = r.pos();
            if (!disableResidual) {
                int nlqMethod = r.bits(3);
                if (nlqMethod != 0) throw new IllegalArgumentException("nlq_method_idc " + nlqMethod);
                r.bits(blDepth); r.bits(blDepth); // nlq_pred_pivot_value[2]
            }
            r.ue(); r.ue(); // num_x / num_y_partitions_minus1 (written as 0)
            long curvesFrom = r.pos();
            for (int cmp = 0; cmp < 3; cmp++)
                for (int p = 0; p < pieces[cmp]; p++) skipMappingPiece(r, denom, p == pieces[cmp] - 1);
            long curvesTo = r.pos();
            // rpu_data_nlq (the EL's parameters): read, then dropped. A MEL's are all "no change".
            boolean fel = false;
            if (!disableResidual) {
                for (int cmp = 0; cmp < 3; cmp++) {
                    long offset = r.bitsL(elDepth);
                    long inMaxInt = r.ue(), inMax = r.bitsL(denom);
                    long slopeInt = r.ue(), slope = r.bitsL(denom);
                    long thrInt = r.ue(), thr = r.bitsL(denom);
                    if (offset != 0 || inMaxInt != 1 || inMax != 0 || slopeInt != 0 || slope != 0 || thrInt != 0 || thr != 0)
                        fel = true;
                }
            }
            if (fel && st != null) st.felRpus++;

            // MEL: the base layer's curves are kept. FEL: they were made for base + EL together, so
            // without the EL they're replaced by a no-op (dovi_tool mode 2 does the same).
            if (fel) {
                for (int cmp = 0; cmp < 3; cmp++) { // one piece over the whole range
                    w.ue(0);
                    w.bits(blDepth, 0);
                    w.bits(blDepth, (1 << blDepth) - 1);
                }
            } else {
                r.copyTo(w, pivotsFrom, pivotsTo);
            }
            w.ue(0); w.ue(0); // num_x / num_y_partitions_minus1
            if (fel) {
                for (int cmp = 0; cmp < 3; cmp++) { // y = 0 + 1.0 * x
                    w.ue(0);        // mapping_idc: polynomial
                    w.ue(0);        // poly_order_minus1: first order
                    w.flag(false);  // linear_interp_flag
                    w.se(0); w.bits(denom, 0);
                    w.se(1); w.bits(denom, 0);
                }
            } else {
                r.copyTo(w, curvesFrom, curvesTo);
            }
        }

        if (dmPresent) {
            w.ue(r.ue()); // affected_dm_metadata_id
            w.ue(r.ue()); // current_dm_metadata_id
            w.ue(r.ue()); // scene_refresh_flag
            for (int c : P81_YCC_TO_RGB) { r.bits(16); w.bits(16, c & 0xFFFF); }
            for (long c : P81_YCC_TO_RGB_OFFSET) { r.bits(32); w.bits(32, c); }
            for (int c : P81_RGB_TO_LMS) { r.bits(16); w.bits(16, c & 0xFFFF); }
            w.bits(16, r.bits(16)); // signal_eotf
            w.bits(16, r.bits(16)); // signal_eotf_param0
            w.bits(16, r.bits(16)); // signal_eotf_param1
            w.bits(32, r.bits(32)); // signal_eotf_param2
            w.bits(5, r.bits(5));   // signal_bit_depth
            r.bits(2); w.bits(2, 0); // signal_color_space: YCbCr
            w.bits(2, r.bits(2));   // signal_chroma_format
            w.bits(2, r.bits(2));   // signal_full_range_flag
            w.bits(12, r.bits(12)); // source_min_pq
            w.bits(12, r.bits(12)); // source_max_pq
            w.bits(10, r.bits(10)); // source_diagonal
            // Extension blocks (CM v2.9, then CM v4.0 if present): copied as they are. Each set starts
            // byte-aligned, so align the output the same way and copy each block whole.
            int sets = 0;
            while (r.remaining() >= 8) {
                if (++sets > 2) throw new IllegalArgumentException("unexpected data after the extension blocks");
                long blocks = r.ue(); w.ue(blocks);
                if (blocks > 255) throw new IllegalArgumentException("num_ext_blocks " + blocks);
                if (blocks > 0) { r.alignZero(); w.align(); }
                for (long i = 0; i < blocks; i++) {
                    long blockLen = r.ue(); w.ue(blockLen);
                    if (blockLen > 4096) throw new IllegalArgumentException("ext_block_length " + blockLen);
                    w.bits(8, r.bits(8)); // ext_block_level
                    for (long b = 0; b < blockLen; b++) w.bits(8, r.bits(8));
                }
            }
        }
        if (r.remaining() >= 8) throw new IllegalArgumentException(r.remaining() + " bits left over");
        w.align();

        byte[] body = w.toByteArray();
        long crc = crc32(body, 1, body.length);
        byte[] rpu = java.util.Arrays.copyOf(body, body.length + 5);
        rpu[body.length] = (byte) (crc >>> 24);
        rpu[body.length + 1] = (byte) (crc >>> 16);
        rpu[body.length + 2] = (byte) (crc >>> 8);
        rpu[body.length + 3] = (byte) crc;
        rpu[body.length + 4] = (byte) 0x80;
        byte[] esc = escape(rpu);
        byte[] outNal = new byte[esc.length + 2];
        outNal[0] = 0x7C; outNal[1] = 0x01;
        System.arraycopy(esc, 0, outNal, 2, esc.length);
        return outNal;
    }

    /** One piece of a mapping curve (polynomial or MMR), read and thrown away. */
    private static void skipMappingPiece(BitReader r, int denom, boolean lastPiece) {
        long idc = r.ue();
        if (idc == 0) { // polynomial
            long order = r.ue() + 1;
            if (order > 3) throw new IllegalArgumentException("poly_order " + order);
            boolean linearInterp = order == 1 && r.flag();
            if (linearInterp) {
                r.ue(); r.bits(denom);
                if (lastPiece) { r.ue(); r.bits(denom); }
            } else {
                for (long i = 0; i <= order; i++) { r.se(); r.bits(denom); }
            }
        } else if (idc == 1) { // MMR
            int order = r.bits(2) + 1;
            if (order > 3) throw new IllegalArgumentException("mmr_order " + order);
            r.se(); r.bits(denom);
            for (int i = 0; i < order; i++)
                for (int j = 0; j < 7; j++) { r.se(); r.bits(denom); }
        } else {
            throw new IllegalArgumentException("mapping_idc " + idc);
        }
    }

    // ---- bits ----

    /** Emulation prevention bytes out: 00 00 03 xx → 00 00 xx. */
    static byte[] unescape(byte[] b, int off, int n) {
        byte[] out = new byte[n];
        int o = 0, zeros = 0;
        for (int i = off; i < off + n; i++) {
            int v = b[i] & 0xFF;
            if (zeros >= 2 && v == 3) { zeros = 0; continue; }
            out[o++] = (byte) v;
            zeros = v == 0 ? zeros + 1 : 0;
        }
        return java.util.Arrays.copyOf(out, o);
    }

    /** Emulation prevention bytes in: 00 00 0x (x <= 3) → 00 00 03 0x. */
    static byte[] escape(byte[] b) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(b.length + 16);
        int zeros = 0;
        for (byte x : b) {
            int v = x & 0xFF;
            if (zeros >= 2 && v <= 3) { out.write(3); zeros = 0; }
            out.write(v);
            zeros = v == 0 ? zeros + 1 : 0;
        }
        return out.toByteArray();
    }

    /** CRC-32/MPEG-2 (what the RPU's rpu_data_crc32 uses). */
    static long crc32(byte[] b, int from, int to) {
        int crc = 0xFFFFFFFF;
        for (int i = from; i < to; i++) {
            crc ^= (b[i] & 0xFF) << 24;
            for (int k = 0; k < 8; k++) crc = (crc & 0x80000000) != 0 ? (crc << 1) ^ 0x04C11DB7 : crc << 1;
        }
        return crc & 0xFFFFFFFFL;
    }

    static final class BitReader {
        private final byte[] b;
        private long pos;
        private final long end;

        BitReader(byte[] b, long startBit, long endBit) { this.b = b; this.pos = startBit; this.end = endBit; }

        long remaining() { return end - pos; }

        long pos() { return pos; }

        /** Copies bits [from, to) of the same data to {@code w}, without moving this reader. */
        void copyTo(BitWriter w, long from, long to) {
            BitReader c = new BitReader(b, from, to);
            while (c.remaining() > 0) {
                int n = (int) Math.min(32, c.remaining());
                w.bits(n, c.bitsL(n));
            }
        }

        boolean flag() { return bits(1) == 1; }

        int bits(int n) { return (int) bitsL(n); }

        long bitsL(int n) {
            if (n == 0) return 0;
            if (pos + n > end) throw new IllegalArgumentException("ran past the end of the RPU");
            long v = 0;
            for (int i = 0; i < n; i++, pos++) v = (v << 1) | ((b[(int) (pos >>> 3)] >> (7 - (pos & 7))) & 1);
            return v;
        }

        long ue() {
            int zeros = 0;
            while (bits(1) == 0) if (++zeros > 31) throw new IllegalArgumentException("bad exp-Golomb code");
            return ((1L << zeros) - 1) + bitsL(zeros);
        }

        long se() {
            long k = ue();
            return (k & 1) == 1 ? (k + 1) / 2 : -(k / 2);
        }

        void alignZero() {
            while ((pos & 7) != 0) if (bits(1) != 0) throw new IllegalArgumentException("non-zero alignment bit");
        }
    }

    static final class BitWriter {
        private byte[] b;
        private long pos;

        BitWriter(int cap) { b = new byte[Math.max(16, cap)]; }

        void flag(boolean v) { bits(1, v ? 1 : 0); }

        void bits(int n, long v) {
            for (int i = n - 1; i >= 0; i--, pos++) {
                int byteAt = (int) (pos >>> 3);
                if (byteAt >= b.length) b = java.util.Arrays.copyOf(b, b.length * 2);
                if (((v >>> i) & 1) != 0) b[byteAt] |= (byte) (0x80 >>> (pos & 7));
            }
        }

        void ue(long v) {
            long x = v + 1;
            int len = 63 - Long.numberOfLeadingZeros(x);
            bits(len, 0);
            bits(len + 1, x);
        }

        void se(long v) { ue(v > 0 ? 2 * v - 1 : -2 * v); }

        void align() { while ((pos & 7) != 0) bits(1, 0); }

        byte[] toByteArray() { return java.util.Arrays.copyOf(b, (int) ((pos + 7) >>> 3)); }
    }
}
