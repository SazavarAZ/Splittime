package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.BridgeMessage
import ru.fotofinish.splittime.protocol.BridgeSensorState
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.LineSplitter
import ru.fotofinish.splittime.protocol.ResultDetector
import ru.fotofinish.splittime.protocol.SensorConfig
import ru.fotofinish.splittime.protocol.SensorReply
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.parseBridgeAddress

class ProtocolTest {
    @Test
    fun commandsMatchIosPadding() {
        assertEquals("#n005", Cmd.athlete(5))
        assertEquals("#n012", Cmd.athlete(12))
        assertEquals("#f00", Cmd.mode(0))
        assertEquals("#f04", Cmd.mode(4))
        assertEquals("#!0001", Cmd.group(1))
        assertEquals("#i1-2", Cmd.sensorId(1, 2))
        assertEquals("#ah", Cmd.auto(false))
        assertEquals("#aa", Cmd.auto(true))
        assertEquals("#o3", Cmd.sensor(3))
        assertEquals("#j0", Cmd.contacts(false))
        assertEquals("#b1", Cmd.board(1))
        assertEquals("#T", Cmd.sync)
        assertEquals("#u", Cmd.dnf)
        assertEquals("#c", Cmd.reset)
    }

    @Test
    fun addressParsesHostAndPort() {
        assertEquals("192.168.4.1" to 8888, parseBridgeAddress(""))
        assertEquals("192.168.4.1" to 8888, parseBridgeAddress("192.168.4.1"))
        assertEquals("10.0.0.8" to 9000, parseBridgeAddress("10.0.0.8:9000"))
    }

    @Test
    fun splitterSplitsCrlfAndGluedBridgeLine() {
        val splitter = LineSplitter()
        val lines = splitter.append("Fin: 00-00-31-48\r\n12.345@state connected HC-06\n".toByteArray())
        assertEquals(listOf("Fin: 00-00-31-48", "12.345", "@state connected HC-06"), lines)
        assertFalse(splitter.hasPending)
    }

    @Test
    fun tailStaysPendingUntilFlush() {
        val splitter = LineSplitter()
        assertTrue(splitter.append("Fin: 00-00-01-".toByteArray()).isEmpty())
        assertTrue(splitter.hasPending)
        assertEquals(listOf("Fin: 00-00-01-00"), splitter.append("00\r\n".toByteArray()))
    }

    @Test
    fun bridgeMessages() {
        val state = BridgeMessage.parse("@state connected HC-06") as BridgeMessage.State
        assertEquals(BridgeSensorState.Connected("HC-06"), state.state)
        assertTrue(BridgeMessage.parse("@pong") is BridgeMessage.Pong)
        assertTrue(BridgeMessage.parse("@auth required") is BridgeMessage.AuthRequired)
        assertTrue(BridgeMessage.parse("@auth fail") is BridgeMessage.AuthFailed)
        val stamp = BridgeMessage.parse("@ts 1500") as BridgeMessage.Stamp
        assertEquals(1500L, stamp.ms)
        val rec = BridgeMessage.parse("@rec 4 1700000000000 7 Fin: 00-00-31-48") as BridgeMessage.Record
        assertEquals(4, rec.record.seq)
        assertEquals(7, rec.record.athlete)
        assertEquals("Fin: 00-00-31-48", rec.record.text)
        val logged = BridgeMessage.parse("@logged 9 Fin: 00-00-10-00") as BridgeMessage.Logged
        assertEquals(9, logged.seq)
        assertEquals("Fin: 00-00-10-00", logged.text)
        val dev = BridgeMessage.parse("@dev AA:BB:CC:DD:EE:FF -70 HC-06") as BridgeMessage.Device
        assertEquals("AA:BB:CC:DD:EE:FF", dev.device.mac)
        assertEquals(-70, dev.device.rssi)
    }

    @Test
    fun sensorTimes() {
        val fin = SensorReply.parse("Fin: 00-00-31-48") as SensorReply.Finish
        assertEquals(31.48, fin.seconds, 0.0001)
        val res = SensorReply.parse("Res: 00:00:10:43") as SensorReply.Finish
        assertEquals(10.43, res.seconds, 0.0001)
        val start = SensorReply.parse("Start 3: 26/12/11 18-01-02") as SensorReply.Start
        assertEquals(3, start.number)
        assertEquals("31.48", TimeFormat.format(31.48))
        assertEquals("1:02.50", TimeFormat.format(62.5))
        assertEquals("18.60", TimeFormat.format(18.6099))
        assertFalse(ResultDetector.looksLikeTime("Num 5 St: 00-00-01-00 Fin: 00-00-31-48"))
        assertTrue(ResultDetector.looksLikeTime("Fin: 00-00-31-48"))
        assertFalse(ResultDetector.looksLikeTime("Vbat= 3.92"))
        assertTrue(ResultDetector.isServiceCommand("#e"))
        assertFalse(ResultDetector.isServiceCommand("#T"))
        assertTrue(ResultDetector.isServiceCommand("#t17.45.00"))
    }

    @Test
    fun sensorConfigFromQuery() {
        val c = SensorConfig.parse("z: !=0001_i=1-2_ver=3.3_b=0_Vbat=3.92_p=6_o=3_h=2_f=0_a=h_j=0")
        assertEquals("0001", c?.group)
        assertEquals(1, c?.number)
        assertEquals(2, c?.total)
        assertEquals(0, c?.mode)
        assertEquals(false, c?.isAuto)
        assertEquals(3, c?.external)
        assertEquals(0, c?.contacts)
        assertEquals(3.92, c?.battery ?: 0.0, 0.001)
        assertEquals("СТАРТ", c?.roleTitle)
        assertNull(SensorConfig.parse("Ok"))
        assertEquals(10 to 2, SensorConfig.parseId("A-2"))
    }
}
