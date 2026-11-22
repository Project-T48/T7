/*
 *
 */
package com.projectt48.T7.records;

/**
 * Where a former master stands once an emergency replaced it (route {@code identityFormer}, step {@code state},
 * IDENTITY.md §5.7 of HiF).
 *
 * @param state     {@code frozen} (it keeps everything until the user chooses), {@code secondary} (a return to the
 *                  master it had replaced left it: it erased its master data)
 * @param version   the version of the chain it keeps
 * @param canReturn the chain ends with the emergency that replaced it: it may sign a return
 */
public record formerState(String state, long version, boolean canReturn) {
}
