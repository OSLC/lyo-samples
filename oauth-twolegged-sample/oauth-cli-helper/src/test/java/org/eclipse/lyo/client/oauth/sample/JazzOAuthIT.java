package org.eclipse.lyo.client.oauth.sample;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.FileInputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.util.Locale;
import java.util.Properties;

import javax.xml.parsers.DocumentBuilderFactory;

import net.oauth.OAuthAccessor;
import net.oauth.OAuthMessage;

import org.apache.http.HttpResponse;
import org.apache.http.client.HttpClient;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.DefaultHttpClient;
import org.apache.http.util.EntityUtils;
import org.junit.Assume;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.After;
import org.junit.Test;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;

public class JazzOAuthIT {

	private static Properties consumerProperties;
	private static String targetUrl;

	private HttpClient client;

	@BeforeClass
	public static void configure() throws Exception {
		Assume.assumeTrue("Set -Djazz.oauth.enabled=true to run Jazz integration tests",
				Boolean.parseBoolean(setting("jazz.oauth.enabled")));
		targetUrl = required("jazz.oauth.url");
		consumerProperties = load(required("jazz.oauth.properties"));
	}

	@Before
	public void setUp() {
		client = new DefaultHttpClient();
	}

	@After
	public void tearDown() {
		client.getConnectionManager().shutdown();
	}

	@Test
	public void emptyTokenReturnsRdf() throws Exception {
		JazzResponse response = execute(consumerProperties, false);

		assertEquals(200, response.status);
		assertTrue(response.contentType.contains("application/rdf+xml"));
		Document document = parseXml(response.body);
		assertEquals("RDF", document.getDocumentElement().getLocalName());
	}

	@Test
	public void omittedTokenIsRejectedByJazz() throws Exception {
		JazzResponse response = execute(consumerProperties, true);

		assertEquals(400, response.status);
		assertTrue(response.errorDetails().contains("parameter_absent"));
	}

	@Test
	public void wrongSecretIsRejected() throws Exception {
		Properties wrongProperties = new Properties();
		wrongProperties.putAll(consumerProperties);
		wrongProperties.setProperty("consumer_secret", "wrongSecret");
		JazzResponse response = execute(wrongProperties, false);

		assertEquals(401, response.status);
		assertTrue(response.errorDetails().contains("signature_invalid"));
	}

	@Test
	public void consumerWithoutFunctionalUserIsRejected() throws Exception {
		String path = setting("jazz.oauth.unassigned.properties");
		Assume.assumeTrue("Set -Djazz.oauth.unassigned.properties to a separate consumer without a functional user",
				path != null);
		JazzResponse response = execute(load(path), false);

		assertEquals(401, response.status);
		assertTrue(response.errorDetails().contains("invalid_expired_token"));
	}

	private JazzResponse execute(Properties properties, boolean omitToken) throws Exception {
		OAuthAccessor accessor = OAuthClient.getOAuthAccessor(properties);
		if (omitToken) {
			accessor.accessToken = null;
		}
		OAuthMessage message = OAuthClient.newRequestMessage(targetUrl, accessor);
		HttpGet request = new HttpGet(targetUrl);
		request.setHeader("Accept", "application/rdf+xml");
		request.setHeader("Authorization", message.getAuthorizationHeader(null));
		request.setHeader("OSLC-Core-Version", "2.0");
		HttpResponse httpResponse = client.execute(request);
		String body = httpResponse.getEntity() == null ? "" : EntityUtils.toString(httpResponse.getEntity());
		return new JazzResponse(httpResponse.getStatusLine().getStatusCode(),
				header(httpResponse, "Content-Type"), header(httpResponse, "WWW-Authenticate"), body);
	}

	private static Document parseXml(String body) throws Exception {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		return factory.newDocumentBuilder().parse(new InputSource(new StringReader(body)));
	}

	private static String header(HttpResponse response, String name) {
		return response.getFirstHeader(name) == null ? "" : response.getFirstHeader(name).getValue();
	}

	private static Properties load(String path) throws Exception {
		Properties properties = new Properties();
		try (InputStream input = new FileInputStream(path)) {
			properties.load(input);
		}
		return properties;
	}

	private static String required(String name) {
		String value = setting(name);
		if (value == null || value.trim().isEmpty()) {
			throw new IllegalStateException("Missing required Jazz integration setting: " + name);
		}
		return value;
	}

	private static String setting(String name) {
		String value = System.getProperty(name);
		if (value == null) {
			value = System.getenv(name.replace('.', '_').toUpperCase(Locale.ROOT));
		}
		return value;
	}

	private static final class JazzResponse {
		private final int status;
		private final String contentType;
		private final String authenticate;
		private final String body;

		private JazzResponse(int status, String contentType, String authenticate, String body) {
			this.status = status;
			this.contentType = contentType;
			this.authenticate = authenticate;
			this.body = body;
		}

		private String errorDetails() {
			return authenticate + " " + body;
		}
	}
}
