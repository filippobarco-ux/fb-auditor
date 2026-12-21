// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor

/**
 * Links shown in the "About" dialog. Fill them in before the public release;
 * a button whose link is empty is not shown.
 */
object AppInfo {
    const val AUTHOR = "Filippo Barco"
    const val LICENSE_NAME = "GPL-3.0-or-later"
    const val LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"

    /** e.g. https://github.com/<user>/fb-auditor */
    const val SOURCE_URL = "https://github.com/filippobarco-ux/fb-auditor"

    /** e.g. https://ko-fi.com/<user> */
    const val DONATE_URL = "https://ko-fi.com/filippob"
}
