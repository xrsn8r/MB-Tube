package app.materialbox.tube.core

import com.liskovsoft.sharedutils.prefs.GlobalPreferences
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import com.liskovsoft.youtubeapi.service.YouTubeSignInService
import com.liskovsoft.googlecommon.service.oauth.YouTubeAccount
import com.liskovsoft.youtubeapi.service.internal.YouTubeAccountManager
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Opening the app again while signed in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RestoreTest {
    /** As in a new process. */
    private fun fresh() = listOf(GlobalPreferences::class.java, YouTubeServiceManager::class.java, YouTubeSignInService::class.java, YouTubeAccountManager::class.java)
        .forEach { c -> c.getDeclaredField("sInstance").apply { isAccessible = true }.set(null, null) }

    @Test fun theFirstAnswerAlreadyHasTheAccount() {
        val app = RuntimeEnvironment.getApplication()
        repeat(20) {
            fresh(); GlobalPreferences.instance(app).setMediaServiceAccountData(YouTubeAccount.fromToken("not a real one").toString())
            fresh()
            val said = JSONObject(Entry(app, app.applicationInfo.sourceDir ?: "").apply("accounts", "{}"))
            assertEquals("$it: $said", 1, said.getJSONArray("ok").length())
        }
        fresh(); GlobalPreferences.instance(app).setMediaServiceAccountData(null); fresh()
    }
}
