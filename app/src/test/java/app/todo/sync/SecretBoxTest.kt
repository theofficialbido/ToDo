package app.todo.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import javax.crypto.KeyGenerator

class SecretBoxTest {
    private fun key() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun opensWhatItSealedAndNeverRepeatsItself() {
        val key = key()
        val sealed = SecretBox.seal(key, "ABCD-1234")
        assertEquals("ABCD-1234", SecretBox.open(key, sealed))
        assertNotEquals(sealed, SecretBox.seal(key, "ABCD-1234"))
    }

    @Test
    fun refusesAnotherKeyAndDamagedText() {
        val sealed = SecretBox.seal(key(), "ABCD-1234")
        assertNull(SecretBox.open(key(), sealed))
        assertNull(SecretBox.open(key(), "not base64!"))
        assertNull(SecretBox.open(key(), ""))
    }
}
