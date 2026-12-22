/*
 * Copyright 2023 the original author or authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package it.smartcommunitylab.aac.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.smartcommunitylab.aac.Config;
import it.smartcommunitylab.aac.auth.WithMockUserAuthentication;
import it.smartcommunitylab.aac.bootstrap.BootstrapConfig;
import it.smartcommunitylab.aac.oauth.OAuth2ConfigUtils;
import it.smartcommunitylab.aac.oauth.OAuth2TestUtils;
import it.smartcommunitylab.aac.oauth.model.ClientRegistration;
import it.smartcommunitylab.aac.oauth.store.ExtTokenStore;
import java.io.Serializable;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/*
 * A deleted user must not obtain tokens anymore: its access and refresh
 * tokens are removed on delete, a refresh and the exchange of a code issued
 * before the delete are refused at the token endpoint.
 * Only the tokens of the removed user are revoked, the other users keep theirs.
 * Each test uses its own reserved user of realm "test" (del-token-* in
 * bootstrap-test.yaml), so the users shared with other tests are untouched.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class UserTokenRevocationTest {

    private static final String REALM = "test";

    private static final String REFRESH_USER = "del-token-refresh";
    private static final String REFRESH_ID = "d0000005-0000-4000-8000-000000000005";
    private static final String CODE_USER = "del-token-code";
    private static final String CODE_ID = "d0000006-0000-4000-8000-000000000006";
    private static final String SELF_DELETED_USER = "del-token-self";
    private static final String SELF_DELETED_ID = "d0000007-0000-4000-8000-000000000007";
    private static final String KEPT_USER = "del-token-keep";
    private static final String KEPT_ID = "d0000008-0000-4000-8000-000000000008";
    private static final String INTROSPECT_USER = "del-token-introspect";
    private static final String INTROSPECT_ID = "d0000009-0000-4000-8000-000000000009";
    private static final String OTHER_USER = "del-token-other";
    private static final String OTHER_ID = "d000000f-0000-4000-8000-00000000000f";
    private static final String PASSWORD = "test123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserManager userManager;

    @Autowired
    private BootstrapConfig config;

    @Autowired
    private ExtTokenStore tokenStore;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private String clientId;
    private String clientSecret;

    @BeforeEach
    public void setUp() {
        ClientRegistration client = OAuth2ConfigUtils.with(config).client();
        clientId = client.getClientId();
        clientSecret = client.getClientSecret();
    }

    @AfterEach
    public void cleanUp() {
        // the kept user is shared by several tests: leave it without tokens
        tokenStore.removeTokensBySubject(KEPT_ID);
    }

    @Test
    @WithMockUserAuthentication(username = REFRESH_USER, realm = REALM)
    public void refreshAfterUserRemoval_errInvalidGrant() throws Exception {
        String refreshToken = OAuth2TestUtils.getUserRefreshTokenViaAuthCodeWithBasicAuth(mockMvc, clientId, clientSecret);
        assertThat(tokenStore.findTokensBySubject(REFRESH_ID)).isNotEmpty();

        UserDeleteTestUtils.runAsAdmin(() -> userManager.removeUser(REALM, REFRESH_ID));

        // tokens are removed on delete, so the refresh is refused
        assertThat(tokenStore.findTokensBySubject(REFRESH_ID)).isEmpty();
        assertThat(tokenStore.readRefreshToken(refreshToken)).isNull();
        UserTokenTestUtils.assertInvalidGrant(UserTokenTestUtils.refresh(mockMvc, clientId, clientSecret, refreshToken, 400));
    }

    @Test
    @WithMockUserAuthentication(username = CODE_USER, realm = REALM)
    public void codeIssuedBeforeUserRemoval_errInvalidGrant() throws Exception {
        String code = UserTokenTestUtils.getAuthorizationCode(mockMvc, clientId, Config.SCOPE_OPENID);

        UserDeleteTestUtils.runAsAdmin(() -> userManager.removeUser(REALM, CODE_ID));

        UserTokenTestUtils.assertInvalidGrant(UserTokenTestUtils.exchangeCode(mockMvc, clientId, clientSecret, code, 400));
    }

    @Test
    @WithMockUserAuthentication(username = SELF_DELETED_USER, realm = REALM)
    public void refreshAfterSelfDelete_errInvalidGrant() throws Exception {
        String refreshToken = OAuth2TestUtils.getUserRefreshTokenViaAuthCodeWithBasicAuth(mockMvc, clientId, clientSecret);

        // the user deletes its own account from the console
        mockMvc
            .perform(MockMvcRequestBuilders.delete(UserDeleteTestUtils.CONSOLE_DETAILS_URL + SELF_DELETED_ID))
            .andExpect(status().isOk());

        assertThat(tokenStore.findTokensBySubject(SELF_DELETED_ID)).isEmpty();
        assertThat(tokenStore.readRefreshToken(refreshToken)).isNull();
        UserTokenTestUtils.assertInvalidGrant(UserTokenTestUtils.refresh(mockMvc, clientId, clientSecret, refreshToken, 400));
    }

    @Test
    @WithMockUserAuthentication(username = INTROSPECT_USER, realm = REALM)
    public void accessTokenAfterUserRemoval_inactive() throws Exception {
        String accessToken = OAuth2TestUtils.getUserAccessTokenViaAuthCodeWithBasicAuth(mockMvc, clientId, clientSecret);
        assertThat(OAuth2TestUtils.introspectTokenWithBasicAuth(mockMvc, accessToken, "", clientId, clientSecret)).isTrue();

        UserDeleteTestUtils.runAsAdmin(() -> userManager.removeUser(REALM, INTROSPECT_ID));

        assertThat(OAuth2TestUtils.introspectTokenWithBasicAuth(mockMvc, accessToken, "", clientId, clientSecret)).isFalse();
    }

    @Test
    @WithMockUserAuthentication(username = OTHER_USER, realm = REALM)
    public void removeUserKeepsOtherUsersTokens() throws Exception {
        // the removed user holds a refresh token, the kept one an access token
        String otherRefreshToken = OAuth2TestUtils.getUserRefreshTokenViaAuthCodeWithBasicAuth(mockMvc, clientId, clientSecret);
        Map<String, Serializable> kept = UserTokenTestUtils.passwordGrant(mockMvc, clientId, clientSecret, KEPT_USER, PASSWORD);
        String keptAccessToken = (String) kept.get(OAuth2ParameterNames.ACCESS_TOKEN);

        UserDeleteTestUtils.runAsAdmin(() -> userManager.removeUser(REALM, OTHER_ID));

        // the tokens of the removed user are revoked, refresh tokens included
        assertThat(tokenStore.findTokensBySubject(OTHER_ID)).isEmpty();
        assertThat(tokenStore.readRefreshToken(otherRefreshToken)).isNull();
        UserTokenTestUtils.assertInvalidGrant(
            UserTokenTestUtils.refresh(mockMvc, clientId, clientSecret, otherRefreshToken, 400)
        );

        // the tokens of the other user are untouched
        assertThat(tokenStore.findTokensBySubject(KEPT_ID)).isNotEmpty();
        assertThat(OAuth2TestUtils.introspectTokenWithBasicAuth(mockMvc, keptAccessToken, "", clientId, clientSecret))
            .isTrue();
    }

    @Test
    @WithMockUserAuthentication(username = KEPT_USER, realm = REALM)
    public void removeTokensWithNullSubject_noError() throws Exception {
        String refreshToken = OAuth2TestUtils.getUserRefreshTokenViaAuthCodeWithBasicAuth(mockMvc, clientId, clientSecret);

        // nothing to match without a subject: no error, no token removed
        assertThatCode(() -> tokenStore.removeTokensBySubject(null)).doesNotThrowAnyException();
        assertThat(tokenStore.findRefreshTokensBySubject(null)).isEmpty();

        assertThat(tokenStore.readRefreshToken(refreshToken)).isNotNull();
    }

    @Test
    @WithMockUserAuthentication(username = KEPT_USER, realm = REALM)
    public void removeTokensWithoutAccessToken_refreshRemoved() throws Exception {
        String refreshToken = OAuth2TestUtils.getUserRefreshTokenViaAuthCodeWithBasicAuth(mockMvc, clientId, clientSecret);

        // the access token is gone (expired and cleaned up), the refresh token is still stored
        tokenStore.removeAccessTokenUsingRefreshToken(tokenStore.readRefreshToken(refreshToken));
        assertThat(tokenStore.findTokensBySubject(KEPT_ID)).isEmpty();

        tokenStore.removeTokensBySubject(KEPT_ID);

        assertThat(tokenStore.readRefreshToken(refreshToken)).isNull();
    }

    @Test
    @WithMockUserAuthentication(username = KEPT_USER, realm = REALM)
    public void removeTokensInRolledBackTransaction_tokensKept() throws Exception {
        String refreshToken = OAuth2TestUtils.getUserRefreshTokenViaAuthCodeWithBasicAuth(mockMvc, clientId, clientSecret);

        // as when the delete of the user fails after the revoke: the transaction is rolled back
        new TransactionTemplate(transactionManager)
            .executeWithoutResult(tx -> {
                tokenStore.removeTokensBySubject(KEPT_ID);
                assertThat(tokenStore.findTokensBySubject(KEPT_ID)).isEmpty();
                tx.setRollbackOnly();
            });

        // the revoke is part of the transaction: the user keeps its tokens
        assertThat(tokenStore.findTokensBySubject(KEPT_ID)).isNotEmpty();
        assertThat(tokenStore.readRefreshToken(refreshToken)).isNotNull();
    }
}
