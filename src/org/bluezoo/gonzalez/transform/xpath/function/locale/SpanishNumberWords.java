package org.bluezoo.gonzalez.transform.xpath.function.locale;

import java.util.ResourceBundle;

/**
 * Spanish number word formatter.
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 * 
 * <p>Spanish has several special rules:
 * <ul>
 *   <li>16-19 are contracted: diecis\u00E9is, diecisiete, dieciocho, diecinueve</li>
 *   <li>21-29 are contracted: veintiuno, veintid\u00F3s, veintitr\u00E9s, etc.</li>
 *   <li>31+ use "y" between tens and ones: treinta y uno</li>
 *   <li>100 is "cien" alone, but "ciento" when followed by more</li>
 * </ul>
 */
public class SpanishNumberWords implements NumberWordFormatter {
    
    private final ResourceBundle bundle;
    
    private static final String[] ONES = {
        "cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve",
        "diez", "once", "doce", "trece", "catorce", "quince",
        "diecis\u00E9is", "diecisiete", "dieciocho", "diecinueve"
    };
    
    private static final String[] TWENTIES = {
        "veinte", "veintiuno", "veintid\u00F3s", "veintitr\u00E9s", "veinticuatro",
        "veinticinco", "veintis\u00E9is", "veintisiete", "veintiocho", "veintinueve"
    };
    
    private static final String[] TENS = {
        "", "", "veinte", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa"
    };
    
    private static final String[] ORDINALS = {
        "", "primero", "segundo", "tercero", "cuarto", "quinto",
        "sexto", "s\u00E9ptimo", "octavo", "noveno", "d\u00E9cimo",
        "und\u00E9cimo", "duod\u00E9cimo", "decimotercero", "decimocuarto", "decimoquinto",
        "decimosexto", "decimos\u00E9ptimo", "decimoctavo", "decimonoveno", "vig\u00E9simo"
    };
    
    /**
     * Creates a Spanish number formatter.
     *
     * @param bundle the resource bundle for the locale; it is kept but not
     *               consulted, the Spanish words being built in
     */
    public SpanishNumberWords(ResourceBundle bundle) {
        this.bundle = bundle;
    }
    
    @Override
    public String format(int value) {
        if (value == 0) {
            return ONES[0];
        }
        if (value < 0) {
            return "menos " + formatPositive(-value);
        }
        return formatPositive(value);
    }
    
    @Override
    public String formatOrdinal(int value) {
        if (value >= 1 && value <= 20) {
            return ORDINALS[value];
        }
        // For larger numbers, Spanish often uses cardinal + "avo" or specialized forms
        // Simplified: just return cardinal form with "\u00BA" concept
        return format(value) + "\u00BA";
    }
    
    private String formatPositive(int value) {
        if (value < 20) {
            return ONES[value];
        }
        if (value < 30) {
            return TWENTIES[value - 20];
        }
        if (value < 100) {
            int tens = value / 10;
            int ones = value % 10;
            if (ones == 0) {
                return TENS[tens];
            }
            return TENS[tens] + " y " + ONES[ones];
        }
        if (value < 1000) {
            int hundreds = value / 100;
            int remainder = value % 100;
            String h;
            if (hundreds == 1) {
                h = remainder == 0 ? "cien" : "ciento";
            } else if (hundreds == 5) {
                h = "quinientos";
            } else if (hundreds == 7) {
                h = "setecientos";
            } else if (hundreds == 9) {
                h = "novecientos";
            } else {
                h = ONES[hundreds] + "cientos";
            }
            if (remainder > 0) {
                return h + " " + formatPositive(remainder);
            }
            return h;
        }
        if (value < 1000000) {
            int thousands = value / 1000;
            int remainder = value % 1000;
            String t = thousands == 1 ? "mil" : formatPositive(thousands) + " mil";
            if (remainder > 0) {
                return t + " " + formatPositive(remainder);
            }
            return t;
        }
        if (value < 1000000000) {
            int millions = value / 1000000;
            int remainder = value % 1000000;
            String m = millions == 1 ? "un mill\u00F3n" : formatPositive(millions) + " millones";
            if (remainder > 0) {
                return m + " " + formatPositive(remainder);
            }
            return m;
        }
        return Integer.toString(value);
    }
}
