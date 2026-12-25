package app.materialbox.tube.core

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.res.AssetManager
import android.content.res.Resources

/** The app's context, but with the texts and files that are inside the [pack]. SmartTube's code expects to be the app itself. */
internal class PackContext(app: Context, pack: String, private val loader: ClassLoader) : ContextWrapper(app) {
    private val own: Resources = try {
        app.packageManager.getResourcesForApplication(ApplicationInfo(app.applicationInfo).apply { sourceDir = pack; publicSourceDir = pack; splitSourceDirs = null; splitPublicSourceDirs = null; packageName = BuildName })
    } catch (e: Exception) { throw IllegalStateException("The core's files can't be read", e) }

    override fun getApplicationContext(): Context = this
    override fun getResources(): Resources = own
    override fun getAssets(): AssetManager = own.assets
    override fun getClassLoader(): ClassLoader = loader
}

private const val BuildName = "app.materialbox.tube.core"
