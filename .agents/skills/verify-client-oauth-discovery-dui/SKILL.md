---
name: verify-client-oauth-discovery-dui
description: Load when verifying the client-oauth-discovery-dui application end to end, or when an OSLC server's OAuth 1.0 support needs to be checked for interop, e.g. OSLC refimpl.
---

# Verify `client-oauth-discovery-dui` against refimpl

Use this skill for the DUI's service-discovery UI and its OAuth error handling. Use `playwright-cli` for browser steps.

## Setup

On Windows, use Git Bash for Maven commands with dotted properties. The DUI's Spotless apply goal must be skipped during verification so it does not rewrite sources.

```bash
SAMPLES_ROOT="$PWD"
DUI_MODULE="$SAMPLES_ROOT/client-oauth-discovery-dui"
REFIMPL_ROOT="${REFIMPL_ROOT:-C:/src/oslc/jvm/lyo-servers/refimpl}"
```

Build the DUI:

```bash
mvn -f "$DUI_MODULE/pom.xml" -Dspotless.skip=true -Drewrite.skip=true test
```

Start refimpl RM in one process/terminal:

```bash
cd "$REFIMPL_ROOT/src/server-rm"
mvn jetty:run-war
```

Start the DUI in another:

```bash
cd "$DUI_MODULE"
mvn -Dspotless.skip=true -Drewrite.skip=true jetty:run-war
```

The DUI is `http://localhost:8081/`; refimpl root services are `http://localhost:8800/services/rootservices`. For the OAuth browser flow, use `http://127.0.0.1:8081/` for the DUI and keep refimpl at `http://localhost:8800/`. Both applications use a `JSESSIONID` cookie with path `/`; cookies ignore ports, so using `localhost` for both makes the sessions overwrite each other. The DUI callback then starts a new negotiation instead of exchanging the authorized request token.

## Successful Basic-auth discovery

Open a fresh browser session and inspect the page:

```bash
playwright-cli -s=lyo-dui open "http://localhost:8081/"
playwright-cli -s=lyo-dui snapshot
```

Use the snapshot's current refs (they are session-specific):

1. Click **Alt2 - Discover through a rootServices URL, with basic authentication**.
2. Fill `rootServicesUrl` with `http://localhost:8800/services/rootservices`.
3. Fill `username` and `password` with the refimpl's documented test credentials `admin` / `admin`.
4. Submit the Alt2 form.

The verified commands used this form of interaction:

```bash
playwright-cli -s=lyo-dui click <alt2-button-ref>
playwright-cli -s=lyo-dui fill <root-services-textbox-ref> "http://localhost:8800/services/rootservices"
playwright-cli -s=lyo-dui fill <username-textbox-ref> "admin"
playwright-cli -s=lyo-dui fill <password-textbox-ref> "admin"
playwright-cli -s=lyo-dui click <alt2-submit-ref>
playwright-cli -s=lyo-dui snapshot
```

Expected result: the Results section contains `Service Provider Catalog`, the `Default ServiceProvider`, and requirement selection/creation dialogs. There is no `Error!` alert. A missing `favicon.ico` console 404 is unrelated to discovery and can be skipped.

## OAuth error-path check

Return to a fresh discovery page and open **Alt1 - Discover through a rootServices URL, with OAuth 1.0a+j**. Use dummy credentials, not a real consumer secret:

```bash
playwright-cli -s=lyo-dui goto "http://localhost:8081/services/discovery"
playwright-cli -s=lyo-dui snapshot
# Click Alt1, then fill its rootServicesUrl, consumerKey, and consumerSecret fields.
playwright-cli -s=lyo-dui fill <alt1-root-services-ref> "http://localhost:8800/services/rootservices"
playwright-cli -s=lyo-dui fill <consumer-key-ref> "dummyKey"
playwright-cli -s=lyo-dui fill <consumer-secret-ref> "dummySecret"
playwright-cli -s=lyo-dui click <alt1-submit-ref>
playwright-cli -s=lyo-dui snapshot
playwright-cli -s=lyo-dui console error
```

Expected result on the current refimpl: the page renders `Error!` with `consumer_key_rejected`. This verifies the DUI's error presentation; it is not a successful OAuth negotiation. The approved-consumer success flow is documented below.

## Successful OAuth 1.0a+j discovery against refimpl

The following sequence was verified on 2026-12-24 with a newly requested consumer. It does not disable authentication or OAuth signature validation.

1. Open `http://127.0.0.1:8081/services/discovery/requestconsumerkey`. Enter the refimpl root-services URL `http://localhost:8800/services/rootservices`, a consumer name, and a newly generated consumer secret. Submit **Request Key**. Save the returned key and secret only in a local, permission-restricted properties file; never put them in this skill, a report, or a snapshot.
2. Open the provided `/services/oauth/approveKey` link. If the administrator login page appears, fill `css=#id` and `css=#password` with the documented local test credentials `admin` / `admin`, then submit **Continue**. For a reliable Playwright rerun, the direct POST used in the verified rerun is:

   ```bash
   playwright-cli --raw -s=lyo-dui-approval run-code "async page => {
     const callback = await page.locator('#callback').inputValue();
     await page.locator('#id').fill('admin');
     await page.locator('#password').fill('admin');
     const status = await page.evaluate(async () => {
       const form = document.querySelector('#loginForm');
       const response = await fetch('adminLogin', {
         method: 'POST',
         credentials: 'include',
         headers: { 'X-CSRF-Prevent': lyoOAuthConfig.csrfPrevent },
         body: new URLSearchParams(new FormData(form))
       });
       return response.status;
     });
     if (status !== 204) throw new Error('Admin login failed: ' + status);
     await page.goto(callback, { waitUntil: 'domcontentloaded' });
   }"
   ```

   On the consumer approval form, confirm the consumer name. For an exact reproduction of the verified flow, select **Trusted** and click **Allow**; the resulting refimpl store entry was non-provisional with `trusted=true`. Do not assume an untrusted consumer will pass without a separate test. The expected confirmation is `You have approved consumer ...`.
3. Return to `http://127.0.0.1:8081/services/discovery`, expand **Alt1 - Discover through a rootServices URL, with OAuth 1.0a+j**, and fill:
   - `rootServicesUrl`: `http://localhost:8800/services/rootservices`
   - `consumerKey` and `consumerSecret`: the approved values from step 1
   - `parameterStyle`: `BODY` (the verified default)

   Submit the Alt1 form. Refimpl should redirect to `/services/oauth/authorize`.
4. Complete refimpl login and token authorization. The refimpl Dojo submit handler did not reliably issue the POST in Playwright, so the verified workaround sends the form's own POST with its CSRF token and explicit same-origin credentials. Run this while the refimpl authorization page is active:

   ```bash
   playwright-cli --raw -s=lyo-dui-approval run-code "async page => {
     await page.waitForSelector('#loginForm, #authorizationForm');
     if (await page.locator('#loginForm').count()) {
       await page.locator('#id').fill('admin');
       await page.locator('#password').fill('admin');
       const loginStatus = await page.evaluate(async () => {
         const form = document.querySelector('#loginForm');
         const response = await fetch('login', {
           method: 'POST',
           credentials: 'include',
           headers: { 'X-CSRF-Prevent': lyoOAuthConfig.csrfPrevent },
           body: new URLSearchParams(new FormData(form))
         });
         return response.status;
       });
       if (loginStatus !== 204) throw new Error('Refimpl login failed: ' + loginStatus);
       await page.reload();
     }
     await page.waitForSelector('#authorizationForm');
     const callback = await page.locator('#callback').inputValue();
     const approvalStatus = await page.evaluate(async () => {
       const form = document.querySelector('#authorizationForm');
       const response = await fetch('internal/approveToken', {
         method: 'POST',
         credentials: 'include',
         headers: { 'X-CSRF-Prevent': lyoOAuthConfig.csrfPrevent },
         body: new URLSearchParams(new FormData(form))
       });
       return response.status;
     });
     if (approvalStatus !== 204) throw new Error('Token approval failed: ' + approvalStatus);
     await page.goto(callback, { waitUntil: 'domcontentloaded' });
     await page.waitForTimeout(5000);
   }"
   ```

   The callback URL contains the consumer secret in its query string. Do not take snapshots or run `tab-list` while that URL is active, and do not print the callback. Redirect the command output if necessary.
5. Verify the result without printing the credential-bearing URL:

   ```bash
   playwright-cli --raw -s=lyo-dui-approval eval "JSON.stringify({ origin: location.origin, path: location.pathname, catalog: document.body.innerText.includes('Service Provider Catalog'), provider: document.body.innerText.includes('Default ServiceProvider'), error: document.body.innerText.includes('Error!') })" --format=string
   playwright-cli --raw -s=lyo-dui-approval console error
   ```

   Expected result: origin `http://127.0.0.1:8081`, path `/services/discovery`, `catalog` and `provider` are `true`, `error` is `false`, and the console has no errors. The verified callback returned HTTP 200 and displayed the catalog, Default ServiceProvider, and requirement dialogs. Refimpl also requested a missing `/oauth/scripts/authorize.js` (404) during the approval page load; the approval endpoint still returned 204 and this did not prevent discovery.
