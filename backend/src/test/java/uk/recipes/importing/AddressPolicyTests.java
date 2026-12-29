package uk.recipes.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AddressPolicyTests {

	private static InetAddress ip(String literal) throws UnknownHostException {
		return InetAddress.getByName(literal); // literals only: no DNS lookups in these tests
	}

	@ParameterizedTest
	@ValueSource(strings = { "127.0.0.1", "127.1.2.3", "0.0.0.0", "10.0.0.5", "172.16.0.1", "172.31.255.255",
			"192.168.1.1", "169.254.169.254", "100.64.0.1", "224.0.0.1", "255.255.255.255", "192.0.2.10",
			"198.18.0.1", "::1", "::", "fe80::1", "fc00::1", "fd12:3456::1", "ff02::1", "::ffff:127.0.0.1",
			"::ffff:10.0.0.1", "::ffff:169.254.169.254", "2002:7f00:0001::1", "2001:db8::1", "64:ff9b::a9fe:a9fe" })
	void refusesPrivateAndLocalAddresses(String literal) throws UnknownHostException {
		assertThat(AddressPolicy.PUBLIC_ONLY.allows(ip(literal))).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = { "151.101.0.1", "8.8.8.8", "172.32.0.1", "100.128.0.1", "2a00:1450:4009:81f::200e",
			"::ffff:151.101.0.1" })
	void allowsPublicAddresses(String literal) throws UnknownHostException {
		assertThat(AddressPolicy.PUBLIC_ONLY.allows(ip(literal))).isTrue();
	}
}
