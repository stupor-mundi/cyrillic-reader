package org.stupormundi.epub2json;

/**
 * One entry of a labels (overlay) file: paragraphs {@code from} to {@code to} (inclusive, indexes as printed in
 * the report and as in the output file) get this kind. Used for what the automatic rules miss.
 */
public class LabelRange {

    public int from;

    public int to;

    public String kind;
}
