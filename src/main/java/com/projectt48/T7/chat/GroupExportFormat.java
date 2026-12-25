package com.projectt48.T7.chat;

/**
 * The format of the files of an export of groups (HiF EXPORT.md): each group becomes one {@code <idGroup>.<extension>}
 * file of the zip, written by HiF with globalModel. Properties is not offered (owner, 2026-11-30).
 */
public enum GroupExportFormat {

    JSON("json"),
    XML("xml"),
    YAML("yaml");

    private final String extension;

    GroupExportFormat(String extension) {
        this.extension = extension;
    }

    /** The extension of the files in the zip, without the dot. */
    public String extension() {
        return extension;
    }
}
