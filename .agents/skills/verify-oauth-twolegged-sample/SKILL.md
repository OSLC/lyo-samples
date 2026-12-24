---
name: verify-oauth-twolegged-sample
description: Load when verifying the oauth-twolegged-sample client/server end to end, and OAuth 1.0-related compatibility checks on e.g. OSLC refimpl or Jazz.
---

# Verify `oauth-twolegged-sample`

Use this skill to test the sample client and provider, and to record whether another OSLC system can serve the same two-legged request.

## Setup

The following commands were tested under Git Bash for Windows.

```bash
SAMPLES_ROOT="$PWD"
OAUTH_SAMPLE="$SAMPLES_ROOT/oauth-twolegged-sample/oauth.sample"
CLI_MODULE="$SAMPLES_ROOT/oauth-twolegged-sample/oauth-cli-helper"
CLI_JAR="$CLI_MODULE/target/oauth-cli-helper.jar"
REFIMPL_ROOT="${REFIMPL_ROOT:-C:/src/oslc/jvm/lyo-servers/refimpl}"
SKILL_DIR="$SAMPLES_ROOT/.agents/skills/verify-oauth-twolegged-sample"
```

Build both modules without allowing the rewrite plugin to edit sources:

```bash
mvn -f "$OAUTH_SAMPLE/pom.xml" test -Drewrite.skip=true
mvn -f "$CLI_MODULE/pom.xml" test -Drewrite.skip=true
mvn -f "$CLI_MODULE/pom.xml" package -DskipTests -Drewrite.skip=true
mvn -f "$OAUTH_SAMPLE/pom.xml" dependency:build-classpath -Dmdep.outputFile=target/classpath.txt -Drewrite.skip=true
```

Initialize the sample consumer store. The support class works with the Jena version used by this module and avoids relying on a global `tdbloader` installation:

```bash
TMP_STORE_CLASSES=$(mktemp -d)
CP=$(cat "$OAUTH_SAMPLE/target/classpath.txt")
javac -cp "$CP" -d "$TMP_STORE_CLASSES" "$SKILL_DIR/InitConsumerStore.java"
java -cp "$(cygpath -w "$TMP_STORE_CLASSES");$CP" InitConsumerStore \
  "$(cygpath -w "$OAUTH_SAMPLE/RDFStore")" \
  "$(cygpath -w "$OAUTH_SAMPLE/data/consumer-dummy.ttl")"
```

Start the sample provider in one process/terminal:

```bash
cd "$OAUTH_SAMPLE"
mvn jetty:run-exploded -Drewrite.skip=true
```

The provider is `http://localhost:8080/sample/rest/hello`.

## Positive and negative checks

Run the current CLI against the sample provider:

```bash
java -jar "$CLI_JAR" "http://localhost:8080/sample/rest/hello"
```

Expected result: `HTTP/1.1 200 OK`, body `Hello World!`, and an Authorization header containing `oauth_token=""`.

To check the RFC-permitted omitted-token form, make a temporary copy of `OAuthClient.java` with only the `accessor.accessToken = "";` line removed, retaining `accessor.tokenSecret = "";`. Compile that copy into a temporary classes directory and place it before the CLI jar on the classpath. Run the same main class and URL. Against the sample provider, expected result is `200 OK`, `Hello World!`, and no `oauth_token` parameter in the Authorization header. The signature must still be present and valid. Do not expect this form to work against every external provider; Jazz 7.2 rejected it in the verified configuration.

Check that signature validation is still active by using a temporary properties directory with `consumer_key=dummyKey` and a deliberately wrong `consumer_secret`:

```bash
BAD_PROPS=$(mktemp -d)
printf 'consumer_key=dummyKey\nconsumer_secret=wrongSecret\n' > "$BAD_PROPS/oauth.properties"
java -cp "$(cygpath -w "$BAD_PROPS");$(cygpath -w "$CLI_JAR")" \
  org.eclipse.lyo.client.oauth.sample.OAuthClient \
  "http://localhost:8080/sample/rest/hello"
```

Expected result: `401 Unauthorized` with `oauth_problem="signature_invalid"`. Repeat with the temporary omitted-token classes first on the classpath; the sample provider must also return `signature_invalid`.

Confirm that the endpoint is still protected without credentials:

```bash
curl -i "http://localhost:8080/sample/rest/hello"
```

Expected result: `401 Unauthorized`, `oauth_problem="parameter_absent"`, and `oauth_parameters_absent="oauth_consumer_key"`.

## Jazz 7.2 interop check

Prompt the user for a Jazz URL and functional-user credentials, e.g. via a `.env` file. Use `playwright-cli` for the administration flow and record the semantic steps below. Browser refs are session-specific.

1. Open `/qm/` and sign in with the supplied devtest account.
2. Open Administration, then `Consumers (Inbound)` (`#action=com.ibm.team.repository.admin.configureOAuth`).
3. Under `Register Consumer`, choose a consumer key, enter a dedicated test consumer name and secret twice, and select `Trusted` only for an authorized devtest registration. Click `Register`.
4. In `Authorized Keys`, select the new row and click `Edit Consumer`.
5. Set `Functional User ID` through `Select User...` to an existing devtest user with the required access, confirm the selection, and click `Finish`.
6. Create a temporary `oauth.properties` containing the new `consumer_key` and `consumer_secret`, with restricted permissions. Do not record the secret.

The verified Jazz 7.2 sequence required the functional-user assignment. Before it was assigned, the empty-token request returned `401 invalid_expired_token`; after assignment, the same request returned `200 OK` with `application/rdf+xml` and an RDF root element.

Test the protected QM TRS endpoint with the actual rebuilt CLI jar:

```bash
java -cp "<temporary-properties-directory>;<path-to-oauth-cli-helper.jar>" \
  org.eclipse.lyo.client.oauth.sample.OAuthClient \
  "https://<jazz-host>:9443/qm/trs2"
```

Expected Jazz results in the verified configuration:

- Empty `oauth_token=""` with an empty token secret and the functional user: `200 OK`, RDF.
- Omitted `oauth_token`: `400 Bad Request`, `oauth_problem="parameter_absent"`.
- Wrong consumer secret: `401 Unauthorized`, `oauth_problem="signature_invalid"`.
- No credentials: a redirect to Jazz's login/authentication endpoint, not a successful protected response.

Consumer registration is application-specific. A key registered in QM returned `invalid_consumer_key` on `/rm/trs2`; register separately in RM if that application must be tested. Do not claim RM interoperability from the QM result.

## Refimpl (in-)compatibility check

Start refimpl RM separately:

```bash
cd "$REFIMPL_ROOT/src/server-rm"
mvn jetty:run-war
```

Confirm the control endpoint first:

```bash
curl -i "http://localhost:8800/services/rootservices"
```

Then run the CLI against the protected catalog with a temporary `oauth.properties` containing a refimpl consumer key/secret. Do not print or commit the secret:

```bash
java -cp "<temporary-properties-directory>;<path-to-oauth-cli-helper.jar>" \
  org.eclipse.lyo.client.oauth.sample.OAuthClient \
  "http://localhost:8800/services/catalog/singleton"
```

Record the HTTP status and `WWW-Authenticate` value. On the current refimpl checkout, expect a `401` (`token_rejected` for an empty-token client, or a generic authentication challenge for a missing-token client). Report this as the refimpl limitation. A future passing refimpl test requires a separately authorized refimpl implementation and a trusted, non-provisional test consumer; do not claim success from the sample-provider or Jazz result alone.

## Automated tests

Run the hermetic unit tests with:

```bash
mvn -f "$CLI_MODULE/pom.xml" test -Drewrite.skip=true
```

`OAuthClientTest` covers empty-token and omitted-token signing, independent signature validation, and wrong-secret rejection. The `JazzOAuthIT` Failsafe test is opt-in; normal `mvn test` and `mvn verify` runs skip it unless explicitly enabled.

Run the live Jazz checks with an external properties file and protected URL:

```bash
mvn -f "$CLI_MODULE/pom.xml" verify -Drewrite.skip=true \
  -Djazz.oauth.enabled=true \
  -Djazz.oauth.url="https://<jazz-host>:9443/qm/trs2" \
  -Djazz.oauth.properties="C:/path/to/oauth.properties"
```

The equivalent environment variables are `JAZZ_OAUTH_ENABLED`, `JAZZ_OAUTH_URL`, and `JAZZ_OAUTH_PROPERTIES`. Do not commit or print the properties file. The optional `jazz.oauth.unassigned.properties` setting enables the separate `invalid_expired_token` test; it requires a different consumer with no functional user and is otherwise skipped.
