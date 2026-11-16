/*
 *
 */
package com.projectt48.T7.records;

import java.util.List;

/**
 * What the old master gives at the third step of a normal migration (route {@code identityLeave}, step {@code token};
 * HiF IDENTITY.md §5.4): the export, to carry to the new server, and the one-time code that goes with it.
 *
 * @param documents the export, as compact documents
 * @param code      the migration code, given once: the new server asks for it with the export
 */
public record migrationExport(List<String> documents, String code) {
}
