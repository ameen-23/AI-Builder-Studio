package com.ameen.aibuilderstudio

import android.app.Application
import com.ameen.aibuilderstudio.data.StudioDb
import com.ameen.aibuilderstudio.data.Workspace
import com.ameen.aibuilderstudio.security.SecretStore

class StudioApp : Application() {
    val db by lazy { StudioDb.create(this) }
    val secrets by lazy { SecretStore(this) }
    val workspace by lazy { Workspace(filesDir) }
}
