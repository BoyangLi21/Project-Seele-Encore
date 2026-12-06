package com.projectseele.mesh;

import java.math.BigInteger;

/**
 * Writes numbers the way the Python asset tools wrote them into the mesh JSON:
 * repr(float) (shortest round-trip digits, Ryu) and plain integers. Pure integer
 * arithmetic, so the text does not depend on the JDK's Double.toString.
 */
public final class MeshNumberText
{
    private static final int POW5_INV_BITCOUNT = 125;
    private static final int POW5_BITCOUNT = 125;
    private static final long[] POW5_INV_LO = new long[342];
    private static final long[] POW5_INV_HI = new long[342];
    private static final long[] POW5_LO = new long[326];
    private static final long[] POW5_HI = new long[326];
    private static final BigInteger MASK64 = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);
    private static final long[] POW10 = new long[19];
    private static final byte[] DIGIT_PAIRS = new byte[200];

    static
    {
        POW10[0] = 1;
        for (int i = 1; i < POW10.length; i++) POW10[i] = POW10[i - 1] * 10;
        for (int i = 0; i < 100; i++)
        {
            DIGIT_PAIRS[i << 1] = (byte) ('0' + i / 10);
            DIGIT_PAIRS[(i << 1) + 1] = (byte) ('0' + i % 10);
        }
        for (int i = 0; i < POW5_INV_LO.length; i++)
        {
            BigInteger pow = BigInteger.valueOf(5).pow(i);
            BigInteger inv = BigInteger.ONE.shiftLeft(pow.bitLength() - 1 + POW5_INV_BITCOUNT).divide(pow).add(BigInteger.ONE);
            POW5_INV_LO[i] = inv.and(MASK64).longValue();
            POW5_INV_HI[i] = inv.shiftRight(64).longValue();
            if (i < POW5_LO.length)
            {
                BigInteger split = pow.shiftRight(pow.bitLength() - POW5_BITCOUNT);
                POW5_LO[i] = split.and(MASK64).longValue();
                POW5_HI[i] = split.shiftRight(64).longValue();
            }
        }
    }

    /** Python's repr text longest form: sign, 17 digits, point, "e-308". */
    static final int MAX_LENGTH = 32;

    /** Appends Python's repr of {@code value}; false for NaN and infinities. */
    public static boolean appendPythonFloat(StringBuilder out, double value)
    {
        byte[] text = new byte[MAX_LENGTH];
        int length = writePythonFloat(text, 0, value);
        if (length < 0) return false;
        for (int i = 0; i < length; i++) out.append((char) text[i]);
        return true;
    }

    /** Appends {@code value} as a JSON integer; false when it is not one exactly. */
    public static boolean appendInteger(StringBuilder out, double value)
    {
        byte[] text = new byte[MAX_LENGTH];
        int length = writeInteger(text, 0, value);
        if (length < 0) return false;
        for (int i = 0; i < length; i++) out.append((char) text[i]);
        return true;
    }

    /** Writes Python's repr of {@code value} at {@code at}; the end position, or -1 for NaN and infinities. */
    static int writePythonFloat(byte[] out, int at, double value)
    {
        long bits = Double.doubleToRawLongBits(value);
        int ieeeExponent = (int) ((bits >>> 52) & 0x7FF);
        long ieeeMantissa = bits & ((1L << 52) - 1);
        if (ieeeExponent == 0x7FF) return -1;
        if (bits < 0) out[at++] = '-';
        if (ieeeExponent == 0 && ieeeMantissa == 0) return zero(out, at);
        long[] decimal = shortest(ieeeMantissa, ieeeExponent);
        return layout(out, at, decimal[0], (int) decimal[1]);
    }

    /** Writes {@code value} as a JSON integer; the end position, or -1 when it is not one exactly. */
    static int writeInteger(byte[] out, int at, double value)
    {
        if (!(Math.abs(value) < 0x1p53) || value != Math.rint(value)) return -1;
        if (value == 0 && Double.doubleToRawLongBits(value) != 0) return -1;
        long integer = (long) value;
        if (integer < 0) out[at++] = '-';
        return digits(out, at, Math.abs(integer), digitCount(Math.abs(integer)));
    }

    /**
     * Writes the repr of a decimal key's value (see {@link MeshBinary}): its digits
     * without trailing zeros are the shortest round trip whenever the key came from
     * a token that was already Python's repr, which the encoder checks.
     */
    static int writeDecimal(byte[] out, int at, long key, int scale)
    {
        long magnitude = key >= 0 ? key : ~key;
        if (key < 0) out[at++] = '-';
        if (magnitude == 0) return zero(out, at);
        int exponent = -scale;
        while (magnitude % 10 == 0)
        {
            magnitude /= 10;
            exponent++;
        }
        return layout(out, at, magnitude, exponent);
    }

    private static int zero(byte[] out, int at)
    {
        out[at] = '0';
        out[at + 1] = '.';
        out[at + 2] = '0';
        return at + 3;
    }

    /** Python's float layout of digits * 10^exponent. */
    private static int layout(byte[] out, int at, long digits, int exponent)
    {
        int length = digitCount(digits);
        int point = length + exponent;
        if (point <= -4 || point > 16)
        {
            int end = digits(out, at + 1, digits, length);
            out[at] = out[at + 1];
            if (length > 1) out[at + 1] = '.';
            else end--;
            out[end++] = 'e';
            int power = point - 1;
            out[end++] = (byte) (power < 0 ? '-' : '+');
            power = Math.abs(power);
            if (power < 10) out[end++] = '0';
            return digits(out, end, power, digitCount(power));
        }
        if (point <= 0)
        {
            out[at++] = '0';
            out[at++] = '.';
            for (int i = point; i < 0; i++) out[at++] = '0';
            return digits(out, at, digits, length);
        }
        if (point < length)
        {
            int end = digits(out, at + 1, digits, length);
            System.arraycopy(out, at + 1, out, at, point);
            out[at + point] = '.';
            return end;
        }
        at = digits(out, at, digits, length);
        for (int i = length; i < point; i++) out[at++] = '0';
        out[at++] = '.';
        out[at++] = '0';
        return at;
    }

    /** {@code length} must be digitCount(value); value is non-negative. */
    private static int digits(byte[] out, int at, long value, int length)
    {
        int end = at + length;
        int i = end;
        while (value >= 100000000L)
        {
            long high = value / 100000000L;
            int low = (int) (value - high * 100000000L);
            value = high;
            for (int k = 0; k < 4; k++)
            {
                int rest = low / 100;
                int pair = (low - rest * 100) << 1;
                out[--i] = DIGIT_PAIRS[pair + 1];
                out[--i] = DIGIT_PAIRS[pair];
                low = rest;
            }
        }
        int small = (int) value;
        while (small >= 100)
        {
            int rest = small / 100;
            int pair = (small - rest * 100) << 1;
            out[--i] = DIGIT_PAIRS[pair + 1];
            out[--i] = DIGIT_PAIRS[pair];
            small = rest;
        }
        if (small >= 10)
        {
            out[--i] = DIGIT_PAIRS[(small << 1) + 1];
            out[--i] = DIGIT_PAIRS[small << 1];
        }
        else
        {
            out[--i] = (byte) ('0' + small);
        }
        return end;
    }

    private static int digitCount(long value)
    {
        if (value < 10) return 1;
        int guess = ((64 - Long.numberOfLeadingZeros(value)) * 1233) >>> 12;
        return value >= POW10[guess] ? guess + 1 : guess;
    }

    /** Ryu d2s: {decimal significand, decimal exponent} of the shortest round trip. */
    private static long[] shortest(long ieeeMantissa, int ieeeExponent)
    {
        int e2;
        long m2;
        if (ieeeExponent == 0)
        {
            e2 = 1 - 1023 - 52 - 2;
            m2 = ieeeMantissa;
        }
        else
        {
            e2 = ieeeExponent - 1023 - 52 - 2;
            m2 = (1L << 52) | ieeeMantissa;
        }
        boolean even = (m2 & 1) == 0;
        boolean acceptBounds = even;
        long mv = 4 * m2;
        int mmShift = ieeeMantissa != 0 || ieeeExponent <= 1 ? 1 : 0;
        long vr, vp, vm;
        int e10;
        boolean vmIsTrailingZeros = false;
        boolean vrIsTrailingZeros = false;
        if (e2 >= 0)
        {
            int q = log10Pow2(e2) - (e2 > 3 ? 1 : 0);
            e10 = q;
            int k = POW5_INV_BITCOUNT + pow5bits(q) - 1;
            int i = -e2 + q + k;
            vr = mulShift(mv, POW5_INV_LO[q], POW5_INV_HI[q], i);
            vp = mulShift(mv + 2, POW5_INV_LO[q], POW5_INV_HI[q], i);
            vm = mulShift(mv - 1 - mmShift, POW5_INV_LO[q], POW5_INV_HI[q], i);
            if (q <= 21)
            {
                if (mv % 5 == 0) vrIsTrailingZeros = pow5Factor(mv) >= q;
                else if (acceptBounds) vmIsTrailingZeros = pow5Factor(mv - 1 - mmShift) >= q;
                else if (pow5Factor(mv + 2) >= q) vp--;
            }
        }
        else
        {
            int q = log10Pow5(-e2) - (-e2 > 1 ? 1 : 0);
            e10 = q + e2;
            int i = -e2 - q;
            int k = pow5bits(i) - POW5_BITCOUNT;
            int j = q - k;
            vr = mulShift(mv, POW5_LO[i], POW5_HI[i], j);
            vp = mulShift(mv + 2, POW5_LO[i], POW5_HI[i], j);
            vm = mulShift(mv - 1 - mmShift, POW5_LO[i], POW5_HI[i], j);
            if (q <= 1)
            {
                vrIsTrailingZeros = true;
                if (acceptBounds) vmIsTrailingZeros = mmShift == 1;
                else vp--;
            }
            else if (q < 63)
            {
                vrIsTrailingZeros = (mv & ((1L << q) - 1)) == 0;
            }
        }
        int removed = 0;
        int lastRemovedDigit = 0;
        long output;
        if (vmIsTrailingZeros || vrIsTrailingZeros)
        {
            while (vp / 10 > vm / 10)
            {
                vmIsTrailingZeros &= vm % 10 == 0;
                vrIsTrailingZeros &= lastRemovedDigit == 0;
                lastRemovedDigit = (int) (vr % 10);
                vr /= 10;
                vp /= 10;
                vm /= 10;
                removed++;
            }
            if (vmIsTrailingZeros)
            {
                while (vm % 10 == 0)
                {
                    vrIsTrailingZeros &= lastRemovedDigit == 0;
                    lastRemovedDigit = (int) (vr % 10);
                    vr /= 10;
                    vp /= 10;
                    vm /= 10;
                    removed++;
                }
            }
            if (vrIsTrailingZeros && lastRemovedDigit == 5 && vr % 2 == 0) lastRemovedDigit = 4;
            output = vr + ((vr == vm && (!acceptBounds || !vmIsTrailingZeros)) || lastRemovedDigit >= 5 ? 1 : 0);
        }
        else
        {
            boolean roundUp = false;
            if (vp / 100 > vm / 100)
            {
                roundUp = vr % 100 >= 50;
                vr /= 100;
                vp /= 100;
                vm /= 100;
                removed += 2;
            }
            while (vp / 10 > vm / 10)
            {
                roundUp = vr % 10 >= 5;
                vr /= 10;
                vp /= 10;
                vm /= 10;
                removed++;
            }
            output = vr + (vr == vm || roundUp ? 1 : 0);
        }
        return new long[] {output, e10 + removed};
    }

    private static int pow5bits(int e)
    {
        return ((e * 1217359) >>> 19) + 1;
    }

    private static int log10Pow2(int e)
    {
        return (e * 78913) >>> 18;
    }

    private static int log10Pow5(int e)
    {
        return (e * 732923) >>> 20;
    }

    private static int pow5Factor(long value)
    {
        int count = 0;
        while (value > 0 && value % 5 == 0)
        {
            value /= 5;
            count++;
        }
        return count;
    }

    /** floor(m * (hi:lo) / 2^j) for m below 2^55 and 64 < j < 128. */
    private static long mulShift(long m, long lo, long hi, int j)
    {
        long high1 = unsignedMultiplyHigh(m, hi);
        long low1 = m * hi;
        long high0 = unsignedMultiplyHigh(m, lo);
        long sum = high0 + low1;
        if (Long.compareUnsigned(sum, high0) < 0) high1++;
        int shift = j - 64;
        return (high1 << (64 - shift)) | (sum >>> shift);
    }

    private static long unsignedMultiplyHigh(long a, long b)
    {
        return Math.multiplyHigh(a, b) + ((a >> 63) & b) + ((b >> 63) & a);
    }

    private MeshNumberText() {}
}
