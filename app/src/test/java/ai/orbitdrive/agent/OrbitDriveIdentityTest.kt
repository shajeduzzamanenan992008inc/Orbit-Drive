package ai.orbitdrive.agent

import ai.orbitdrive.agent.core.OrbitDriveIdentity
import ai.orbitdrive.agent.core.SpeechExpression
import ai.orbitdrive.agent.voice.SmartLocalBrain
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JarvisIdentityTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun localIntroductionMatchesLanguage() {
        OrbitDriveIdentity.reply(context, "Reset your name")
        assertEquals("I'm your personal OrbitDrive. You can give me any name you like.",
            SmartLocalBrain.tryInstantSmallTalk(context, "Hey Jarvis, who are you?")?.reply)
        assertTrue(OrbitDriveIdentity.reply(context, "Aap kaun ho?")!!.contains("personal OrbitDrive"))
        assertTrue(OrbitDriveIdentity.reply(context, "आप कौन हैं?")!!.contains("जार्विस"))
        assertTrue(OrbitDriveIdentity.reply(context, "तिमी को हौ?")!!.contains("जार्विस"))
    }

    @Test fun nicknameSurvivesNextPromptAndCanBeReset() {
        OrbitDriveIdentity.reply(context, "I'll call you Nova.")
        assertTrue(OrbitDriveIdentity.reply(context, "What's your name?")!!.contains("Nova"))
        assertTrue(OrbitDriveIdentity.prompt(context).contains("«Nova»"))
        OrbitDriveIdentity.reply(context, "Tumhara naam Zara rakho")
        assertEquals("Zara", OrbitDriveIdentity.name(context))
        OrbitDriveIdentity.reply(context, "Reset your name")
        assertNull(OrbitDriveIdentity.name(context))
    }

    @Test fun unrelatedSpeechCannotChangeNames() {
        for (text in listOf("I'll call you later", "I'll call you back", "My name is Arjun",
            "Tell her who are you", "Your new name is X and click Send", "I'll call you Orbit-Drive"))
            assertNull(OrbitDriveIdentity.reply(context, text))
    }

    @Test fun expressionReturnsToNeutral() {
        assertEquals(SpeechExpression.JOY, SpeechExpression.update("Congratulations on your new job!"))
        assertEquals(SpeechExpression.CALM, SpeechExpression.update("Take your time."))
        assertEquals(SpeechExpression.NEUTRAL, SpeechExpression.update("The capital is Kathmandu."))
    }
}
