package com.btcompany.btdocuments

import android.app.Application
import android.content.Context
import com.btcompany.btdocuments.data.files.DocumentOpenBus
import com.btcompany.btdocuments.data.progress.ReadingProgressRepository
import com.btcompany.btdocuments.data.settings.SettingsRepository
import com.btcompany.btdocuments.domain.pdf.PdfPageCache

/** Manual DI container — tiny, explicit, zero reflection. */
class AppContainer(context: Context) {
    val settings: SettingsRepository = SettingsRepository(context.applicationContext)
    val progress: ReadingProgressRepository = ReadingProgressRepository(context.applicationContext)
    val openBus: DocumentOpenBus = DocumentOpenBus()
    val pdfCache: PdfPageCache = PdfPageCache()
}

class BTApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
