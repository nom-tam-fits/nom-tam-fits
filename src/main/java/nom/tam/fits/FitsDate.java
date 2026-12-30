package nom.tam.fits;

import java.text.DecimalFormat;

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

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ISO timestamp support for FITS headers. Such timestamps are used with <code>DATE</code> style header keywords, such
 * as <code>DATE-OBS</code> or <code>DATE-END</code>.
 */
public class FitsDate implements Comparable<FitsDate> {

    private int year = -1;

    private int month = -1;

    private int mday = -1;

    private int hour = -1;

    private int minute = -1;

    private int second = -1;

    private int millisecond = -1;

    /**
     * Convert a FITS date string to a Java <CODE>Date</CODE> object.
     *
     * @param  dStr          the FITS date
     *
     * @throws FitsException if <CODE>dStr</CODE> does not contain a valid FITS date.
     */
    public FitsDate(String dStr) throws FitsException {
        // if the date string is null, we are done
        if (dStr == null || dStr.isEmpty()) {
            return;
        }

        Matcher match = NEW_REGEX.matcher(dStr);
        if (match.matches()) {
            // The regex match ensures we can never get a NumberFormatException here...
            year = Integer.parseInt(match.group(NEW_FORMAT_YEAR_GROUP));
            month = getInt(match.group(NEW_FORMAT_MONTH_GROUP));
            mday = getInt(match.group(NEW_FORMAT_DAY_OF_MONTH_GROUP));
            hour = getInt(match.group(NEW_FORMAT_HOUR_GROUP));
            minute = getInt(match.group(NEW_FORMAT_MINUTE_GROUP));
            second = getInt(match.group(NEW_FORMAT_SECOND_GROUP));
            millisecond = getMilliseconds(match.group(NEW_FORMAT_MILLISECOND_GROUP));
            if (millisecond >= 1000) {
                second++;
                millisecond -= 1000;
            }
        } else {
            // The regex match ensures we can never get a NumberFormatException here...
            match = OLD_REGEX.matcher(dStr);
            if (!match.matches()) {
                if (dStr.trim().isEmpty()) {
                    return;
                }
                throw new FitsException("Bad FITS date string \"" + dStr + '"');
            }
            year = 1900 + getInt(match.group(OLD_FORMAT_YEAR_GROUP));
            month = getInt(match.group(OLD_FORMAT_MONTH_GROUP));
            mday = getInt(match.group(OLD_FORMAT_DAY_OF_MONTH_GROUP));
        }
    }

    private static int getInt(String value) throws NumberFormatException {
        return (value != null) ? Integer.parseInt(value) : -1;
    }

    private static int getMilliseconds(String value) throws NumberFormatException {
        return (value == null || value.length() <= 1) ? -1 : (int) Math.round(1000.0 * Double.parseDouble(value));
    }

    /**
     * Get a Java Date object corresponding to this FITS date. Note, that modern Java deprecated most of the
     * functionality of the `Date` class. Instead, users should now prefer the {@link #toCalendar()} method to return a
     * date/time breakdown of the FITS timestamp.
     *
     * @return The Java Date object, or <code>null</code> if the date has not be initialized.
     * 
     * @see    #toCalendar()
     */
    public Date toDate() {
        GregorianCalendar cal = toCalendar();
        if (cal == null) {
            return null;
        }

        return cal.getTime();
    }

    /**
     * Returns the UTC milliseconds since the UNIX epoch (1970 Jan 1), such as may be used for Java time-based methods.
     * 
     * @return                       [ms] UTC milliseconds since the start of the UNIX epoch (1970 Jan 1).
     *
     * @throws IllegalStateException if the date has not be initialized
     * 
     * @since                        1.24
     * 
     * @see                          #toCalendar()
     */
    public long toTimeInMillis() throws IllegalStateException {
        GregorianCalendar cal = toCalendar();
        if (cal == null) {
            throw new IllegalStateException("date was not set or initialized");
        }

        return cal.getTimeInMillis();
    }

    /**
     * Returns the Java calendar date/time that corresponds to this FITS date.
     * 
     * @return the Gregorian calendar date and time in UTC, or <code>null</code> if the date has not been initialized.
     * 
     * @since  1.24
     * 
     * @see    #toTimeInMillis()
     */
    public GregorianCalendar toCalendar() {
        if (month == -1) {
            return null;
        }

        GregorianCalendar cal = new GregorianCalendar(UTC);

        if (year > 0) {
            cal.set(Calendar.ERA, GregorianCalendar.AD);
            cal.set(Calendar.YEAR, year);
        } else {
            cal.set(Calendar.ERA, GregorianCalendar.BC);
            cal.set(Calendar.YEAR, 1 - year);
        }
        cal.set(Calendar.MONTH, month - 1);
        cal.set(Calendar.DAY_OF_MONTH, mday);

        if (hour == -1) {
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
        } else {
            cal.set(Calendar.HOUR_OF_DAY, hour);
            cal.set(Calendar.MINUTE, minute);
            cal.set(Calendar.SECOND, second);
            if (millisecond == -1) {
                cal.set(Calendar.MILLISECOND, 0);
            } else {
                cal.set(Calendar.MILLISECOND, millisecond);
            }
        }
        return cal;
    }

    @Override
    public String toString() {
        if (month == -1) {
            return "";
        }

        // Delegate to the centralized Date -> FITS formatter, but keep the original ".000"
        // omission for values parsed without a fractional-seconds component.
        String formatted = getFitsDateString(toCalendar(), hour != -1);
        if (hour != -1 && millisecond == -1) {
            return formatted.substring(0, formatted.lastIndexOf('.'));
        }
        return formatted;
    }

    @Override
    public boolean equals(Object o) {
        if (o == this) {
            return true;
        }
        if (!(o instanceof FitsDate)) {
            return false;
        }

        return compareTo((FitsDate) o) == 0;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(year) ^ Integer.hashCode(month) ^ Integer.hashCode(mday) ^ Integer.hashCode(hour)
                ^ Integer.hashCode(minute) ^ Integer.hashCode(second) ^ Integer.hashCode(millisecond);
    }

    @Override
    public int compareTo(FitsDate fitsDate) {
        int result = Integer.compare(year, fitsDate.year);
        if (result != 0) {
            return result;
        }

        result = Integer.compare(month, fitsDate.month);
        if (result != 0) {
            return result;
        }

        result = Integer.compare(mday, fitsDate.mday);
        if (result != 0) {
            return result;
        }

        result = Integer.compare(hour, fitsDate.hour);
        if (result != 0) {
            return result;
        }

        result = Integer.compare(minute, fitsDate.minute);
        if (result != 0) {
            return result;
        }

        result = Integer.compare(second, fitsDate.second);
        if (result != 0) {
            return result;
        }

        return Integer.compare(millisecond, fitsDate.millisecond);
    }

    /**
     * Returns the FITS date string for the current date and time.
     * 
     * @return the current date in FITS date format
     * 
     * @see    #getFitsDateString(Calendar)
     * @see    #getFitsDateString(Date)
     * @see    #getFitsDateString(long)
     */
    public static final String getFitsDateString() {
        return getFitsDateString(System.currentTimeMillis());
    }

    /**
     * Returns the FITS date string, with or without the time component, for a specific date and time.
     * <p>
     * Years are formatted per FITS Section 9.1.1 ("[{+,-}C]CCYY"): <code>0</code>-<code>9999</code> as an unsigned
     * 4-digit value, <code>10000</code>-<code>99999</code> as <code>+</code> followed by 5 digits, and
     * <code>-1</code>-<code>-99999</code> as <code>-</code> followed by 5 digits.
     * </p>
     * 
     * @param  millis        [ms] Milliseconds since the UNIX epoch (1970 Jan 1).
     * 
     * @return               a created FITS format date string. Note that the date is not rounded.
     * 
     * @throws FitsException if the year of <code>epoch</code> is outside of the range <code>-99999</code> to
     *                           <code>99999</code> that a FITS date can represent.
     *
     * @since                1.24
     *
     * @see                  #getFitsDateString(long, boolean)
     * @see                  #getFitsDateString(Calendar)
     * @see                  #getFitsDateString()
     */
    public static final String getFitsDateString(long millis) {
        return getFitsDateString(millis, true);
    }

    /**
     * Returns the FITS date string, with or without the time component, for a specific date and time.
     * <p>
     * Years are formatted per FITS Section 9.1.1 ("[{+,-}C]CCYY"): <code>0</code>-<code>9999</code> as an unsigned
     * 4-digit value, <code>10000</code>-<code>99999</code> as <code>+</code> followed by 5 digits, and
     * <code>-1</code>-<code>-99999</code> as <code>-</code> followed by 5 digits.
     * </p>
     * 
     * @param  millis        [ms] Milliseconds since the UNIX epoch (1970 Jan 1).
     * @param  timeOfDay     Whether the time of day information should be included
     * 
     * @return               a created FITS format date string. Note that the date is not rounded.
     * 
     * @throws FitsException if the year of <code>epoch</code> is outside of the range <code>-99999</code> to
     *                           <code>99999</code> that a FITS date can represent.
     *
     * @since                1.24
     *
     * @see                  #getFitsDateString(long)
     * @see                  #getFitsDateString(Calendar, boolean)
     * @see                  #getFitsDateString()
     */
    public static String getFitsDateString(long millis, boolean timeOfDay) {
        GregorianCalendar utc = new GregorianCalendar();
        utc.setTimeInMillis(millis);
        utc.setTimeZone(UTC);

        int fitsYear = toFitsYear(utc.get(Calendar.ERA), utc.get(Calendar.YEAR));

        StringBuilder fitsDate = new StringBuilder(FITS_DATE_STRING_SIZE);
        appendYear(fitsDate, fitsYear);
        fitsDate.append('-');
        appendTwoDigitValue(fitsDate, utc.get(Calendar.MONTH) + 1);
        fitsDate.append('-');
        appendTwoDigitValue(fitsDate, utc.get(Calendar.DAY_OF_MONTH));

        if (timeOfDay) {
            fitsDate.append('T');
            appendTwoDigitValue(fitsDate, utc.get(Calendar.HOUR_OF_DAY));
            fitsDate.append(':');
            appendTwoDigitValue(fitsDate, utc.get(Calendar.MINUTE));
            fitsDate.append(':');
            appendTwoDigitValue(fitsDate, utc.get(Calendar.SECOND));
            fitsDate.append('.');
            appendThreeDigitValue(fitsDate, utc.get(Calendar.MILLISECOND));
        }

        return fitsDate.toString();
    }

    /**
     * Returns the FITS date string for a specific date and time
     * 
     * @param  cal The Gregorian calendate date/time to be converted to FITS format.
     * 
     * @return     a created FITS format date string Java Date object.
     * 
     * @since      1.24
     * 
     * @see        #getFitsDateString(Calendar, boolean)
     * @see        #getFitsDateString(long)
     * @see        #getFitsDateString()
     */
    public static final String getFitsDateString(Calendar cal) {
        return getFitsDateString(cal, true);
    }

    /**
     * Returns the FITS date string, with or without the time component, for a specific date and time.
     * <p>
     * Years are formatted per FITS Section 9.1.1 ("[{+,-}C]CCYY"): <code>0</code>-<code>9999</code> as an unsigned
     * 4-digit value, <code>10000</code>-<code>99999</code> as <code>+</code> followed by 5 digits, and
     * <code>-1</code>-<code>-99999</code> as <code>-</code> followed by 5 digits.
     * </p>
     * 
     * @param  cal           The calendar date/time to be converted to FITS format.
     * @param  timeOfDay     Whether the time of day information should be included
     * 
     * @return               a created FITS format date string. Note that the date is not rounded.
     * 
     * @throws FitsException if the year of <code>epoch</code> is outside of the range <code>-99999</code> to
     *                           <code>99999</code> that a FITS date can represent.
     *
     * @since                1.24
     *
     * @see                  #getFitsDateString(Calendar)
     * @see                  #getFitsDateString(long, boolean)
     * @see                  #getFitsDateString()
     */
    public static String getFitsDateString(Calendar cal, boolean timeOfDay) {
        return getFitsDateString(cal.getTimeInMillis(), timeOfDay);
    }

    /**
     * Returns the FITS date string for a specific date and time
     * 
     * @param  epoch The epoch to be converted to FITS format.
     * 
     * @return       a created FITS format date string Java Date object.
     *
     * @see          #getFitsDateString(Calendar)
     * @see          #getFitsDateString(long)
     */
    public static final String getFitsDateString(Date epoch) {
        return getFitsDateString(epoch, true);
    }

    /**
     * Returns the FITS date string, with or without the time component, for a specific date and time.
     * <p>
     * Years are formatted per FITS Section 9.1.1 ("[{+,-}C]CCYY"): <code>0</code>-<code>9999</code> as an unsigned
     * 4-digit value, <code>10000</code>-<code>99999</code> as <code>+</code> followed by 5 digits, and
     * <code>-1</code>-<code>-99999</code> as <code>-</code> followed by 5 digits.
     * </p>
     * 
     * @param  epoch         The epoch to be converted to FITS format.
     * @param  timeOfDay     Whether the time of day information should be included
     * 
     * @return               a created FITS format date string. Note that the date is not rounded.
     * 
     * @throws FitsException if the year of <code>epoch</code> is outside of the range <code>-99999</code> to
     *                           <code>99999</code> that a FITS date can represent.
     *
     * @see                  #getFitsDateString(Date)
     * @see                  #getFitsDateString(Calendar, boolean)
     * @see                  #getFitsDateString(long, boolean)
     */
    public static String getFitsDateString(Date epoch, boolean timeOfDay) {
        return getFitsDateString(epoch.getTime(), timeOfDay);
    }

    /**
     * Converts a {@link Calendar} era/year pair into the signed FITS year (BC 1 is FITS 0, BC 2 is FITS -1, etc.).
     */
    private static int toFitsYear(int era, int calendarYear) {
        if (era == GregorianCalendar.BC) {
            return 1 - calendarYear;
        }
        return calendarYear;
    }

    /**
     * Appends the FITS Section 9.1.1 representation of a signed astronomical year to the buffer.
     *
     * @throws FitsException if the year is outside of the range that FITS can represent.
     */
    private static void appendYear(StringBuilder buf, int year) {
        if (year < -MAX_FITS_YEAR || year > MAX_FITS_YEAR) {
            throw new FitsException("Year " + year + " is outside of the range [-" + MAX_FITS_YEAR + ":" + MAX_FITS_YEAR
                    + "] that a FITS date can represent");
        }
        if (year < 0 || year > 9999) {
            buf.append(YEAR_FORMAT_5_DIGITS.format(year));
        } else {
            buf.append(YEAR_FORMAT_4_DIGITS.format(year));
        }
    }

    private static void appendThreeDigitValue(StringBuilder buf, int value) {
        if (value <= 99) {
            buf.append('0');
        }
        appendTwoDigitValue(buf, value);
    }

    private static void appendTwoDigitValue(StringBuilder buf, int value) {
        if (value <= 9) {
            buf.append('0');
        }
        buf.append(value);
    }

    /** FITS dates are always UTC dates */
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    private static final Pattern NEW_REGEX = Pattern
            .compile("\\s*((\\d{4}|[+-]\\d{5})-(\\d\\d)-(\\d\\d))(T(\\d\\d):(\\d\\d):(\\d\\d)(\\.(\\d+)?)?)?\\s*");

    private static final int NEW_FORMAT_YEAR_GROUP = 2;

    private static final int NEW_FORMAT_MONTH_GROUP = 3;

    private static final int NEW_FORMAT_DAY_OF_MONTH_GROUP = 4;

    private static final int NEW_FORMAT_HOUR_GROUP = 6;

    private static final int NEW_FORMAT_MINUTE_GROUP = 7;

    private static final int NEW_FORMAT_SECOND_GROUP = 8;

    private static final int NEW_FORMAT_MILLISECOND_GROUP = 9;

    private static final Pattern OLD_REGEX = Pattern.compile("\\s*(\\d\\d)/(\\d\\d)/(\\d\\d)\\s*");

    private static final int OLD_FORMAT_DAY_OF_MONTH_GROUP = 1;

    private static final int OLD_FORMAT_MONTH_GROUP = 2;

    private static final int OLD_FORMAT_YEAR_GROUP = 3;

    /**
     * The largest (and, negated, the smallest) year value permitted by FITS Section 9.1.1 ("[{+,-}C]CCYY" extended to 5
     * digits).
     */
    private static final int MAX_FITS_YEAR = 99999;

    private static final int FITS_DATE_STRING_SIZE = 25;

    private static final DecimalFormat YEAR_FORMAT_4_DIGITS = new DecimalFormat("0000");

    private static final DecimalFormat YEAR_FORMAT_5_DIGITS = new DecimalFormat("+00000;-00000");
}
