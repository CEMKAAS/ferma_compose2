package com.zaroslikov.fermacompose2.ui.start

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProjectRestore @Inject constructor(@ApplicationContext context: Context) {
    internal val guard = RestoreGuard(File(context.noBackupFilesDir, "restore-in-progress"))
}
