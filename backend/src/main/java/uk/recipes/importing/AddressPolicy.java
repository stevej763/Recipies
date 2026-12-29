package uk.recipes.importing;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;

/**
 * Which addresses link import may connect to. The real policy allows only public internet addresses,
 * so a link can't reach the app's own server, its database, the local network or a cloud metadata
 * service.
 */
@FunctionalInterface
interface AddressPolicy {

	boolean allows(InetAddress address);

	AddressPolicy PUBLIC_ONLY = AddressPolicy::isPublic;

	static boolean isPublic(InetAddress address) {
		if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
				|| address.isSiteLocalAddress() || address.isMulticastAddress()) {
			return false;
		}
		byte[] b = address.getAddress();
		if (address instanceof Inet4Address) {
			return isPublicV4(b);
		}
		if (address instanceof Inet6Address) {
			int first = b[0] & 0xff;
			if ((first & 0xfe) == 0xfc) {
				return false; // fc00::/7 unique local
			}
			if (first == 0x20 && (b[1] & 0xff) == 0x01 && (b[2] & 0xff) == 0x0d && (b[3] & 0xff) == 0xb8) {
				return false; // 2001:db8::/32 documentation
			}
			boolean mapped = true; // ::ffff:a.b.c.d and the old ::a.b.c.d carry an IPv4 address
			for (int i = 0; i < 10; i++) {
				mapped &= b[i] == 0;
			}
			boolean compatible = mapped && b[10] == 0 && b[11] == 0;
			mapped &= (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff;
			if (mapped || compatible) {
				return isPublicV4(new byte[] { b[12], b[13], b[14], b[15] });
			}
			if (first == 0x20 && (b[1] & 0xff) == 0x02) {
				return isPublicV4(new byte[] { b[2], b[3], b[4], b[5] }); // 2002::/16 6to4
			}
			if ((b[0] & 0xff) == 0x00 && (b[1] & 0xff) == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b) {
				return isPublicV4(new byte[] { b[12], b[13], b[14], b[15] }); // 64:ff9b::/96 NAT64
			}
			return (first & 0xe0) == 0x20; // only 2000::/3 is global unicast
		}
		return false;
	}

	private static boolean isPublicV4(byte[] b) {
		int a = b[0] & 0xff;
		int c = b[1] & 0xff;
		return !(a == 0 // this network
				|| a == 10 || a == 127 // private, loopback
				|| (a == 100 && c >= 64 && c <= 127) // shared address space (carrier NAT)
				|| (a == 169 && c == 254) // link local, including cloud metadata at 169.254.169.254
				|| (a == 172 && c >= 16 && c <= 31) || (a == 192 && c == 168) // private
				|| (a == 192 && c == 0 && (b[2] & 0xff) == 0) // protocol assignments
				|| (a == 192 && c == 0 && (b[2] & 0xff) == 2) || (a == 198 && c == 51 && (b[2] & 0xff) == 100)
				|| (a == 203 && c == 0 && (b[2] & 0xff) == 113) // documentation
				|| (a == 198 && (c == 18 || c == 19)) // benchmarking
				|| a >= 224); // multicast, reserved and broadcast
	}
}
