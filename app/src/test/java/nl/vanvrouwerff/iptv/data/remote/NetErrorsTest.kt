package nl.vanvrouwerff.iptv.data.remote

import nl.vanvrouwerff.iptv.R
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class NetErrorsTest {

    @Test
    fun `maps failures to a message a viewer can act on`() {
        assertEquals(R.string.net_unknown_host, NetErrors.classify(UnknownHostException("host.tv")).res)
        assertEquals(R.string.net_timeout, NetErrors.classify(SocketTimeoutException()).res)
        assertEquals(R.string.net_denied, NetErrors.classify(HttpStatusException(403)).res)
        assertEquals(NetErrors.Message(R.string.net_server_error, 502), NetErrors.classify(HttpStatusException(502)))
    }

    @Test
    fun `looks at the cause when the wrapper says nothing`() {
        assertEquals(R.string.net_timeout, NetErrors.classify(IllegalStateException(SocketTimeoutException())).res)
        assertEquals(R.string.error_generic, NetErrors.classify(IllegalStateException("x")).res)
    }
}
