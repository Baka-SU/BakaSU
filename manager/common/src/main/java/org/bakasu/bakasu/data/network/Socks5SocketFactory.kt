package org.bakasu.bakasu.data.network

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketAddress
import javax.net.SocketFactory
import okhttp3.Dns
import org.bakasu.bakasu.data.settings.decryptCredentials
import org.bakasu.bakasu.domain.model.ProxyConfig

class Socks5SocketFactory(private val config: ProxyConfig) :
    SocketFactory(),
    Dns {
    private val credentials by lazy { config.decryptCredentials() }

    override fun lookup(hostname: String) = listOf(InetAddress.getByAddress(hostname, ByteArray(4)))

    override fun createSocket(): Socket = object : Socket(Proxy.NO_PROXY) {
        override fun connect(endpoint: SocketAddress, timeout: Int) {
            val target = endpoint as InetSocketAddress
            val previousTimeout = soTimeout
            try {
                super.connect(InetSocketAddress(config.host, config.port), timeout)
                soTimeout = timeout
                openTunnel(target, DataInputStream(getInputStream()), DataOutputStream(getOutputStream().buffered()))
                soTimeout = previousTimeout
            } catch (error: IOException) {
                close()
                throw error
            }
        }
    }

    override fun createSocket(host: String, port: Int): Socket = createSocket().apply {
        connect(InetSocketAddress.createUnresolved(host, port))
    }

    override fun createSocket(address: InetAddress, port: Int): Socket = createSocket().apply {
        connect(InetSocketAddress(address, port))
    }

    override fun createSocket(host: String, port: Int, local: InetAddress?, localPort: Int): Socket = createSocket().apply {
        bind(InetSocketAddress(local, localPort))
        connect(InetSocketAddress.createUnresolved(host, port))
    }

    override fun createSocket(address: InetAddress, port: Int, local: InetAddress?, localPort: Int): Socket = createSocket().apply {
        bind(InetSocketAddress(local, localPort))
        connect(InetSocketAddress(address, port))
    }

    private fun openTunnel(target: InetSocketAddress, input: DataInputStream, output: DataOutputStream) {
        output.write(byteArrayOf(5, 1, 2))
        output.flush()
        if (input.readUnsignedShort() != 0x0502) throw IOException("SOCKS5 authentication required")
        output.writeByte(1)
        output.writeField(credentials.username)
        output.writeField(credentials.password)
        output.flush()
        if (input.readUnsignedShort() != 0x0100) throw IOException("SOCKS5 authentication failed")

        output.write(byteArrayOf(5, 1, 0))
        val host = target.hostString
        val address = target.address
        if (address != null && (':' in host || host.all { it.isDigit() || it == '.' })) {
            output.writeByte(if (address.address.size == 4) 1 else 4)
            output.write(address.address)
        } else {
            output.writeByte(3)
            output.writeField(host)
        }
        output.writeShort(target.port)
        output.flush()
        if (input.readUnsignedShort() != 0x0500 || input.readUnsignedByte() != 0) throw IOException("SOCKS5 connection failed")
        val length = when (input.readUnsignedByte()) {
            1 -> 4
            3 -> input.readUnsignedByte()
            4 -> 16
            else -> throw IOException("Invalid SOCKS5 address")
        }
        input.readFully(ByteArray(length + 2))
    }
}

private fun DataOutputStream.writeField(value: String) {
    val bytes = value.encodeToByteArray()
    if (bytes.size !in 1..255) throw IOException("Invalid SOCKS5 field length")
    writeByte(bytes.size)
    write(bytes)
}
