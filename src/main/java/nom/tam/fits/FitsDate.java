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

    /** [ms] Java timestamp */
    private long timestamp;

    /** Whether the FITS date was specified including the time-of-day components */
    private boolean showTime;

    /** Whether the FITS date included sub-second time specification */
    private boolean showMillis;

    /**
     * Instantiates FITS timestamp from a Java time, that is milliseconds since the UNIX epoch (1970 Jan 1).
     *
     * @param millis [ms] Java time, in milliseconds since 1970 Jan 1.
     *
     * @since        1.24
     *
     * @see          #FitsDate(Calendar)
     * @see          #FitsDate(String)
     * @see          #now()
     */
    public FitsDate(long millis) {
        timestamp = millis;
        showTime = true;
        showMillis = true;
    }

    /**
     * Instantiates FITS timestamp from its string representation.
     *
     * @param calendar A java calendar date instance.
     * 
     * @since          1.24
     * 
     * @see            #FitsDate(long)
     * @see            #FitsDate(String)
     */
    public FitsDate(Calendar calendar) {
        this(calendar.getTimeInMillis());
    }

    /**
     * Instantiates FITS timestamp from its string representation.
     *
     * @param  dStr          A string containi ng a standard FITS / ISO 8601 date representation.
     *
     * @throws FitsException if <CODE>dStr</CODE> does not contain a valid FITS datem or if the argument is
     *                           <code>null</code>.
     * 
     * @see                  #FitsDate(Calendar)
     * @see                  #FitsDate(long)
     */
    public FitsDate(String dStr) throws FitsException {
        // if the date string is null, we are done
        if (dStr == null || dStr.isEmpty()) {
            throw new FitsException("Empty or null date string");
        }

        GregorianCalendar utc = new GregorianCalendar(UTC);

        Matcher match = NEW_REGEX.matcher(dStr);
        if (match.matches()) {
            // The regex match ensures we can never get a NumberFormatException here...
            utc.set(Calendar.YEAR, parseInt(match.group(NEW_FORMAT_YEAR_GROUP)));
            utc.set(Calendar.MONTH, parseInt(match.group(NEW_FORMAT_MONTH_GROUP)) - 1);
            utc.set(Calendar.DAY_OF_MONTH, parseInt(match.group(NEW_FORMAT_DAY_OF_MONTH_GROUP)));

            int h = parseInt(match.group(NEW_FORMAT_HOUR_GROUP));
            if (h >= 0) {
                utc.set(Calendar.HOUR_OF_DAY, h);
                utc.set(Calendar.MINUTE, parseInt(match.group(NEW_FORMAT_MINUTE_GROUP)));
                utc.set(Calendar.SECOND, parseInt(match.group(NEW_FORMAT_SECOND_GROUP)));

                showTime = true;
            } else {
                utc.set(Calendar.HOUR_OF_DAY, 0);
                utc.set(Calendar.MINUTE, 0);
                utc.set(Calendar.SECOND, 0);

                showTime = false;
            }

            int ms = parseMilliseconds(match.group(NEW_FORMAT_MILLISECOND_GROUP));
            if (ms < 0) {
                utc.set(Calendar.MILLISECOND, 0);
                showMillis = false;
            } else {
                utc.set(Calendar.MILLISECOND, ms);
                showMillis = true;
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
            utc.set(Calendar.YEAR, 1900 + parseInt(match.group(OLD_FORMAT_YEAR_GROUP)));
            utc.set(Calendar.MONTH, parseInt(match.group(OLD_FORMAT_MONTH_GROUP)) - 1);
            utc.set(Calendar.DAY_OF_MONTH, parseInt(match.group(OLD_FORMAT_DAY_OF_MONTH_GROUP)));

            utc.set(Calendar.HOUR_OF_DAY, 0);
            utc.set(Calendar.MINUTE, 0);
            utc.set(Calendar.SECOND, 0);
            utc.set(Calendar.MILLISECOND, 0);

            showTime = false;
            showMillis = false;
        }

        timestamp = utc.getTimeInMillis();
    }

    private static int parseInt(String value) throws NumberFormatException {
        return (value != null) ? Integer.parseInt(value) : -1;
    }

    private static int parseMilliseconds(String value) throws NumberFormatException {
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
        return toCalendar().getTime();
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
    public final long getTimeInMillis() throws IllegalStateException {
        return timestamp;
    }

    /**
     * Returns the Java calendar date/time that corresponds to this FITS date.
     * 
     * @return the Gregorian calendar date and time in UTC, or <code>null</code> if the date has not been initialized.
     * 
     * @since  1.24
     * 
     * @see    #getTimeInMillis()
     */
    public GregorianCalendar toCalendar() {
        GregorianCalendar cal = new GregorianCalendar(UTC);
        cal.setTimeInMillis(timestamp);
        return cal;
    }

    @Override
    public String toString() {
        // Delegate to the centralized Date -> FITS formatter, but keep the original ".000"
        // omission for values parsed without a fractional-seconds component.
        String formatted = getFitsDateString(timestamp, showTime);
        if (showTime && !showMillis) {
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
        return Long.hashCode(timestamp) ^ Boolean.hashCode(showTime) ^ Boolean.hashCode(showMillis);
    }

    @Override
    public int compareTo(FitsDate fitsDate) {
        return Long.compare(timestamp, fitsDate.timestamp);
    }

    /**
     * Instantiates FITS timestamp for the current instant (at millisecond precision).
     *
     * @return a new FITS timestamp instance initialized with the current time.
     *
     * @since  1.24
     *
     * @see    #FitsDate(long)
     */
    public static FitsDate now() {
        return new FitsDate(System.currentTimeMillis());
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
     * Converts a calendar era/year pair into the signed FITS year (BC 1 is FITS 0, BC 2 is FITS -1, etc.).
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
