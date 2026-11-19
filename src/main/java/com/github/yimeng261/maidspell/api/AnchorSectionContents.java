package com.github.yimeng261.maidspell.api;

/** Marks the collection used by an EntitySection's persistence index. */
public interface AnchorSectionContents<T> {
    void maidspell$markSectionContents();

    boolean maidspell$isSectionContents();

    boolean maidspell$ensureSectionEntry(T entry);
}
