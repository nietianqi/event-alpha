package com.eventalpha.terms;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One readable document of a filing, reduced to plain text. */
record FilingDocument(String name, String url, String text) {
    private static final Pattern DOCUMENT = Pattern.compile("<DOCUMENT>(.*?)(?:</DOCUMENT>|\\z)", Pattern.DOTALL);
    private static final Pattern HEADER = Pattern.compile("<(TYPE|FILENAME)>([^\\r\\n<]+)");
    private static final Pattern ENTITY = Pattern.compile("&#(x?)([0-9A-Fa-f]{1,6});");

    /** Splits EDGAR's full submission text file; pictures, data files and exhibits without prose are left out. */
    static List<FilingDocument> parseSubmission(String submission, String folderUrl) {
        List<FilingDocument> documents = new ArrayList<>();
        Matcher matcher = DOCUMENT.matcher(submission);
        while (matcher.find()) {
            String body = matcher.group(1);
            int textStart = body.indexOf("<TEXT>");
            if (textStart < 0) {
                continue;
            }
            String type = "";
            String file = "";
            Matcher header = HEADER.matcher(body.substring(0, textStart));
            while (header.find()) {
                if ("TYPE".equals(header.group(1))) {
                    type = header.group(2).trim();
                } else {
                    file = header.group(2).trim();
                }
            }
            String lower = file.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".htm") && !lower.endsWith(".html") && !lower.endsWith(".txt") || type.startsWith("EX-101")) {
                continue;
            }
            String text = plainText(body.substring(textStart + "<TEXT>".length()));
            if (!text.isEmpty()) {
                documents.add(new FilingDocument(type, folderUrl + file, text));
            }
        }
        return documents;
    }

    static String plainText(String html) {
        String text = html.replaceAll("(?is)<(script|style|ix:header)\\b.*?</\\1>", " ")
                .replaceAll("(?s)<[^>]+>", " ");
        text = ENTITY.matcher(text).replaceAll(match -> {
            int code = Integer.parseInt(match.group(2), match.group(1).isEmpty() ? 10 : 16);
            return Character.isValidCodePoint(code) ? Matcher.quoteReplacement(new String(Character.toChars(code))) : " ";
        });
        return text.replace("&nbsp;", " ").replace("&ldquo;", "\"").replace("&rdquo;", "\"").replace("&rsquo;", "'")
                .replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
                .replace('\u00A0', ' ').replace('\u2019', '\'').replace('\u201C', '"').replace('\u201D', '"')
                .replaceAll("\\s+", " ").trim();
    }
}
