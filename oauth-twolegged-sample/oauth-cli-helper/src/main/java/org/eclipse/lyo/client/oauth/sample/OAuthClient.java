/*
 * Copyright (c) 2014 IBM Corporation.
 *
 *	All rights reserved. This program and the accompanying materials
 *	are made available under the terms of the Eclipse Public License v1.0
 *	and Eclipse Distribution License v. 1.0 which accompanies this distribution.
 *
 *	The Eclipse Public License is available at http://www.eclipse.org/legal/epl-v10.html
 *	and the Eclipse Distribution License is available at
 *	http://www.eclipse.org/org/documents/edl-v10.php.
 *
 *	Contributors:
 *
 *	   Samuel Padgett	   - initial API and implementation
 */
package org.eclipse.lyo.client.oauth.sample;

import java.io.IOException;
import java.net.URISyntaxException;
import java.util.Properties;

import net.oauth.OAuthAccessor;
import net.oauth.OAuthConsumer;
import net.oauth.OAuthException;
import net.oauth.OAuthMessage;
import net.oauth.OAuthServiceProvider;

import org.apache.http.Header;
import org.apache.http.HttpResponse;
import org.apache.http.client.HttpClient;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.DefaultHttpClient;
import org.apache.http.util.EntityUtils;

/**
 * A simple client example for two-legged OAuth authentication. It signs
 * requests using the consumer key and secret in
 * {@code src/main/resources/oauth.properties} and dumps the response to the
 * console.
 *
 * <p>Usage: {@code java org.eclipse.lyo.client.oauth.sample.OAuthClient <uri>}
 */
public class OAuthClient
{
	private static Properties oAuthProperties = new Properties();
	static {
		try {
			oAuthProperties.load(OAuthClient.class.getResourceAsStream("/oauth.properties"));
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	public static void main(final String[] args) {
		if (args.length == 0) {
			System.err.println("Usage: java -jar target/oauth-cli-helper.jar <uri>");
			System.exit(1);
		}

		final String uri = args[0];
		try {
			get(uri);
		} catch (Exception e) {
			e.printStackTrace();
			System.exit(1);
		}
	}

	public static void get(final String uri) throws OAuthException, IOException, URISyntaxException {
		final HttpClient client = getClient();
		final OAuthAccessor accessor = getOAuthAccessor();
		final OAuthMessage message = newRequestMessage(uri, accessor);
		final String authHeader = message.getAuthorizationHeader(null);

		System.out.println("GET " + uri);
		System.out.println("Authorization: " + authHeader);
		System.out.println();

		final HttpGet get = new HttpGet(uri);
		get.setHeader("Accept", "application/rdf+xml");
		get.setHeader("Authorization", authHeader);
		get.setHeader("OSLC-Core-Version", "2.0");

		// execute the HTTP request and dump the response to the console
		HttpResponse response = client.execute(get);
		System.out.println(response.getStatusLine());
		for (Header h : response.getAllHeaders()) {
			System.out.println(h.getName() + ": " + h.getValue());
		}
		System.out.println();
		System.out.println(EntityUtils.toString(response.getEntity()));
	}

	private static OAuthAccessor getOAuthAccessor() {
		return getOAuthAccessor(oAuthProperties);
	}

	static OAuthAccessor getOAuthAccessor(Properties properties) {
		final String key = properties.getProperty("consumer_key");
		// treat the secret like a password!
		final String secret = properties.getProperty("consumer_secret");

		// the constructor properties for OAuthServiceProvider are not required for two-legged OAuth
		final OAuthServiceProvider provider = new OAuthServiceProvider(null, null, null);
		final OAuthConsumer consumer = new OAuthConsumer("", key, secret, provider);
		final OAuthAccessor accessor = new OAuthAccessor(consumer);
		accessor.accessToken = "";
		accessor.tokenSecret = "";

		return accessor;
	}

	static OAuthMessage newRequestMessage(String uri, OAuthAccessor accessor)
			throws OAuthException, IOException, URISyntaxException {
		return accessor.newRequestMessage("GET", uri, null);
	}

	private static HttpClient getClient() {
		return new DefaultHttpClient();
	}
}
