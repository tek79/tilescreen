package app.tilescreen.core;

/**
 * An icon in a text (Tessera 0.4.111, docs/ICONS.md "An icon in a text"): for a screen whose hello says `text_icons`
 * the add-on writes each emoji it knows in a name, a title or a state as the Material Design icon that stands for it, as
 * that icon's own character (U+F0000 and up), and leaves every other emoji out. Android draws emoji itself (in colour
 * since 4.4), so the tablet turns each such icon back into an emoji that stands for it: a birthday's cake is a cake
 * again. Before Android 4.4, which has no emoji font, the icon is left out, as the add-on did before the tablet said
 * `text_icons`. The table is the add-on's own (drawn_text.EMOJI with tile_icons.GLYPHS), the first emoji of each icon;
 * test/emoji_table.py writes it.
 */
public final class Emoji {
    private Emoji() {}

    /** Whether Android draws emoji (4.4 and later); set by the app, true in tests. */
    public static volatile boolean drawn = true;

    private static final Object[][] TABLE = {
        {0xF0004, "\uD83D\uDC64"},
        {0xF001D, "\u2708\uFE0F"},
        {0xF0020, "\u23F0\uFE0F"},
        {0xF0028, "\u2757\uFE0F"},
        {0xF002A, "\u26A0\uFE0F"},
        {0xF0045, "\u2193"},
        {0xF004D, "\u2190"},
        {0xF0054, "\u2192"},
        {0xF005D, "\u2191"},
        {0xF0079, "\uD83D\uDD0B"},
        {0xF009A, "\uD83D\uDD14"},
        {0xF00A3, "\uD83D\uDEB2"},
        {0xF00D6, "\uD83D\uDCBC"},
        {0xF00E2, "\uD83E\uDDF9"},
        {0xF00E7, "\uD83D\uDE8C"},
        {0xF00EB, "\uD83C\uDF82"},
        {0xF00ED, "\uD83D\uDCC5"},
        {0xF010B, "\uD83D\uDE97"},
        {0xF0114, "\uD83D\uDCB0"},
        {0xF011B, "\uD83D\uDC31"},
        {0xF012C, "\u2714"},
        {0xF0150, "\uD83D\uDD50"},
        {0xF0156, "\u274C\uFE0F"},
        {0xF0208, "\uD83D\uDC41"},
        {0xF0238, "\uD83D\uDD25"},
        {0xF024A, "\uD83C\uDF38"},
        {0xF024B, "\uD83D\uDCC1"},
        {0xF0297, "\uD83C\uDFAE"},
        {0xF02CB, "\uD83C\uDFA7"},
        {0xF02DC, "\uD83C\uDFE0"},
        {0xF02E3, "\uD83D\uDECF"},
        {0xF02FD, "\u2139\uFE0F"},
        {0xF0322, "\uD83D\uDCBB"},
        {0xF032A, "\uD83C\uDF43"},
        {0xF0335, "\uD83D\uDCA1"},
        {0xF033E, "\uD83D\uDD12"},
        {0xF033F, "\uD83D\uDD13"},
        {0xF034E, "\uD83D\uDCCD"},
        {0xF036C, "\uD83C\uDFA4"},
        {0xF0374, "\u2796\uFE0F"},
        {0xF0387, "\uD83C\uDFB5"},
        {0xF03D3, "\uD83D\uDCE6"},
        {0xF03D8, "\uD83C\uDFA8"},
        {0xF03E4, "\u23F8\uFE0F"},
        {0xF03F2, "\uD83D\uDCDE"},
        {0xF040A, "\u25B6\uFE0F"},
        {0xF0415, "\u2795\uFE0F"},
        {0xF0439, "\uD83D\uDCFB"},
        {0xF044C, "\u267B\uFE0F"},
        {0xF0493, "\u2699\uFE0F"},
        {0xF0498, "\uD83D\uDEE1"},
        {0xF04B2, "\uD83D\uDCA4"},
        {0xF04B9, "\uD83D\uDECB"},
        {0xF04CE, "\u2B50\uFE0F"},
        {0xF04DB, "\u23F9\uFE0F"},
        {0xF0502, "\uD83D\uDCFA"},
        {0xF050F, "\uD83C\uDF21"},
        {0xF051B, "\u23F1\uFE0F"},
        {0xF052C, "\uD83D\uDE86"},
        {0xF0531, "\uD83C\uDF32"},
        {0xF057E, "\uD83D\uDD0A"},
        {0xF0581, "\uD83D\uDD07"},
        {0xF058C, "\uD83D\uDCA7"},
        {0xF0590, "\u2601\uFE0F"},
        {0xF0591, "\uD83C\uDF2B"},
        {0xF0593, "\u26C8\uFE0F"},
        {0xF0594, "\uD83C\uDF19"},
        {0xF0595, "\u26C5\uFE0F"},
        {0xF0597, "\uD83C\uDF27"},
        {0xF0598, "\uD83C\uDF28"},
        {0xF0599, "\u2600\uFE0F"},
        {0xF059D, "\uD83C\uDF2C"},
        {0xF05A1, "\uD83C\uDFCB"},
        {0xF05A9, "\uD83D\uDCF6"},
        {0xF05E0, "\u2705\uFE0F"},
        {0xF05FA, "\uD83E\uDED6"},
        {0xF0606, "\uD83C\uDFCA"},
        {0xF0674, "\u2728\uFE0F"},
        {0xF067D, "\uD83C\uDFB9"},
        {0xF068F, "\uD83D\uDC76"},
        {0xF06A5, "\uD83D\uDD0C"},
        {0xF06A9, "\uD83E\uDD16"},
        {0xF06EE, "\uD83D\uDCEC"},
        {0xF070E, "\uD83C\uDFC3"},
        {0xF0717, "\u2744\uFE0F"},
        {0xF075A, "\uD83C\uDFB6"},
        {0xF0771, "\uD83C\uDFB8"},
        {0xF081B, "\uD83D\uDEAA"},
        {0xF0849, "\uD83D\uDC65"},
        {0xF09A0, "\uD83D\uDEBF"},
        {0xF09AB, "\uD83D\uDEBD"},
        {0xF0A43, "\uD83D\uDC36"},
        {0xF0A66, "\uD83E\uDDE9"},
        {0xF0A70, "\uD83C\uDF7D"},
        {0xF0A79, "\uD83D\uDDD1"},
        {0xF0E44, "\uD83C\uDF81"},
        {0xF0E66, "\uD83C\uDF31"},
        {0xF0FCE, "\uD83C\uDFAC"},
        {0xF1056, "\uD83C\uDF89"},
        {0xF109F, "\u2615\uFE0F"},
        {0xF10D4, "\uD83D\uDCCB"},
        {0xF140B, "\u26A1\uFE0F"},
        {0xF14DE, "\uD83D\uDE80"},
        {0xF1818, "\uD83D\uDEC1"},
        {0xF18F2, "\uD83D\uDD04"},
    };

    private static java.util.Map<Integer, String> byCode;

    private static synchronized java.util.Map<Integer, String> table() {
        if (byCode == null) {
            java.util.Map<Integer, String> m = new java.util.HashMap<Integer, String>();
            for (Object[] row : TABLE) m.put((Integer) row[0], (String) row[1]);
            byCode = m;
        }
        return byCode;
    }

    /** `s` with every icon of the add-on's table an emoji again (or left out, without emoji); null stays null. */
    public static String restore(String s) {
        if (s == null) return null;
        int i = 0, n = s.length();
        while (i < n && !Character.isHighSurrogate(s.charAt(i))) i++;
        if (i == n) return s;
        StringBuilder b = new StringBuilder(n + 8);
        b.append(s, 0, i);
        while (i < n) {
            int cp = s.codePointAt(i);
            int len = Character.charCount(cp);
            if (cp >= 0xF0000 && cp <= 0xFFFFD) {
                String e = table().get(cp);
                if (e != null && drawn) b.append(e);
            } else {
                b.appendCodePoint(cp);
            }
            i += len;
        }
        return b.toString();
    }
}
