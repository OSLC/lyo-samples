package org.eclipse.lyo.client.oauth.sample;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Properties;

import net.oauth.OAuth;
import net.oauth.OAuthAccessor;
import net.oauth.OAuthMessage;
import net.oauth.OAuthProblemException;
import net.oauth.signature.OAuthSignatureMethod;

import org.junit.Test;

public class OAuthClientTest {

	private static final String URI = "https://example.com/qm/trs2";

	@Test
	public void emptyTokenIsSignedWithEmptyTokenSecret() throws Exception {
		OAuthAccessor accessor = OAuthClient.getOAuthAccessor(properties("testSecret"));
		OAuthMessage message = OAuthClient.newRequestMessage(URI, accessor);
		String header = message.getAuthorizationHeader(null);

		assertEquals("", message.getToken());
		assertTrue(header.contains("oauth_token=\"\""));
		assertTrue(header.contains("oauth_signature="));
		OAuthSignatureMethod.newSigner(message, accessor).validate(message);
	}

	@Test
	public void omittedTokenRetainsSignatureValidation() throws Exception {
		OAuthAccessor accessor = OAuthClient.getOAuthAccessor(properties("testSecret"));
		accessor.accessToken = null;
		OAuthMessage message = OAuthClient.newRequestMessage(URI, accessor);
		String header = message.getAuthorizationHeader(null);

		assertNull(message.getToken());
		assertFalse(header.contains("oauth_token="));
		assertTrue(header.contains("oauth_signature="));
		OAuthSignatureMethod.newSigner(message, accessor).validate(message);
	}

	@Test
	public void wrongSecretFailsSignatureValidation() throws Exception {
		OAuthAccessor wrongAccessor = OAuthClient.getOAuthAccessor(properties("wrongSecret"));
		OAuthMessage message = OAuthClient.newRequestMessage(URI, wrongAccessor);
		message.getAuthorizationHeader(null);
		OAuthAccessor correctAccessor = OAuthClient.getOAuthAccessor(properties("testSecret"));

		try {
			OAuthSignatureMethod.newSigner(message, correctAccessor).validate(message);
			fail("A wrong consumer secret must not validate");
		} catch (OAuthProblemException e) {
			assertEquals(OAuth.Problems.SIGNATURE_INVALID, e.getProblem());
		}
	}

	private static Properties properties(String secret) {
		Properties properties = new Properties();
		properties.setProperty("consumer_key", "testKey");
		properties.setProperty("consumer_secret", secret);
		return properties;
	}
}
