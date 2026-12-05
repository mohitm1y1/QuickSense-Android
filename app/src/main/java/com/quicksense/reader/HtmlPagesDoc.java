package com.quicksense.reader;

import android.text.Html;

import java.util.List;

/** TXT, DOCX and EPUB documents, cut into pages of formatted text. */
public class HtmlPagesDoc extends DocumentHandle {
    private final List<String> pages;
    private final boolean softWrapReader;

    /** softWrapReader: plain text files, where Reader view joins lines that were wrapped at the margin. */
    public HtmlPagesDoc(List<String> blocks, boolean softWrapReader) {
        pages = TextTools.paginate(blocks, DocParsers.PAGE_CHARS);
        this.softWrapReader = softWrapReader;
    }

    @Override public int pageCount() { return pages.size(); }

    @Override
    public PageContent load(int page) {
        PageContent pc = new PageContent();
        pc.html = pages.get(page);
        pc.items = TextTools.splitItems(pc.html);
        pc.readerHtml = softWrapReader ? TextTools.reflowHtmlBlock(pc.html) : pc.html;
        pc.plain = Html.fromHtml(pc.readerHtml, Html.FROM_HTML_MODE_LEGACY).toString().replace('\u00A0', ' ')
                .replaceAll("\n{3,}", "\n\n").trim();
        return pc;
    }

    @Override public void close() {}
}
