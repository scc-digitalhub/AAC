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

package it.smartcommunitylab.aac.oauth.store;

import static org.assertj.core.api.Assertions.assertThat;

import it.smartcommunitylab.aac.auth.WithMockUserAuthentication;
import it.smartcommunitylab.aac.bootstrap.BootstrapConfig;
import it.smartcommunitylab.aac.oauth.AACOAuth2AccessToken;
import it.smartcommunitylab.aac.oauth.OAuth2TestConfig;
import it.smartcommunitylab.aac.oauth.OAuth2TestConfig.UserRegistration;
import it.smartcommunitylab.aac.oauth.OAuth2TestUtils;
import it.smartcommunitylab.aac.oauth.model.ClientRegistration;
import it.smartcommunitylab.aac.users.MyUserManager;
import java.util.Collection;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/*
 * The token store indexes access and refresh tokens by subject id, not by
 * username: usernames are not unique across realms.
 * Realms "test" and "two" of bootstrap-test.yaml both hold a user named
 * "test" with a different subject, which is the case under test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class TokenStoreSubjectIndexTest {

    private static final String REALM_ONE = "test";
    private static final String REALM_TWO = "two";
    private static final String USERNAME = "test";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BootstrapConfig config;

    @Autowired
    private ExtTokenStore tokenStore;

    @Autowired
    private MyUserManager myUserManager;

    @Autowired
    private DataSource dataSource;

    private ClientRegistration clientOne;
    private UserRegistration userOne;
    private ClientRegistration clientTwo;
    private UserRegistration userTwo;

    @BeforeEach
    public void setUp() {
        OAuth2TestConfig one = TokenStoreTestUtils.realm(config, REALM_ONE);
        OAuth2TestConfig two = TokenStoreTestUtils.realm(config, REALM_TWO);
        clientOne = one.client();
        userOne = one.user();
        clientTwo = two.client();
        userTwo = two.user();

        // same username, different subjects
        assertThat(userOne.getUsername()).isEqualTo(USERNAME).isEqualTo(userTwo.getUsername());
        assertThat(userOne.getUserId()).isNotBlank().isNotEqualTo(userTwo.getUserId());
    }

    @Test
    public void accessTokenIsStoredBySubject() throws Exception {
        String table = TokenStoreTestUtils.ACCESS_TOKEN_TABLE;
        int before = TokenStoreTestUtils.countBySubject(dataSource, table, userOne.getUserId());

        TokenStoreTestUtils.passwordGrant(mockMvc, clientOne, userOne);

        assertThat(TokenStoreTestUtils.countBySubject(dataSource, table, userOne.getUserId())).isGreaterThan(before);
        // the username is not written anymore, nor usable as lookup key
        assertThat(TokenStoreTestUtils.countBySubject(dataSource, table, USERNAME)).isZero();
        assertThat(tokenStore.findTokensByUserName(USERNAME)).isEmpty();
    }

    @Test
    @WithMockUserAuthentication(username = USERNAME, realm = REALM_ONE)
    public void refreshTokenIsStoredBySubject() throws Exception {
        String table = TokenStoreTestUtils.REFRESH_TOKEN_TABLE;
        int before = TokenStoreTestUtils.countBySubject(dataSource, table, userOne.getUserId());

        OAuth2TestUtils.getUserRefreshTokenViaAuthCodeWithBasicAuth(
            mockMvc,
            clientOne.getClientId(),
            clientOne.getClientSecret()
        );

        assertThat(TokenStoreTestUtils.countBySubject(dataSource, table, userOne.getUserId())).isGreaterThan(before);
        assertThat(TokenStoreTestUtils.countBySubject(dataSource, table, USERNAME)).isZero();
    }

    @Test
    public void sameUsernameInTwoRealms_tokensAreNotMixed() throws Exception {
        TokenStoreTestUtils.passwordGrant(mockMvc, clientOne, userOne);
        TokenStoreTestUtils.passwordGrant(mockMvc, clientTwo, userTwo);

        // each lookup returns only the tokens of its own subject
        assertThat(TokenStoreTestUtils.subjects(tokenStore.findTokensByUserName(userOne.getUserId())))
            .containsExactly(userOne.getUserId());
        assertThat(TokenStoreTestUtils.subjects(tokenStore.findTokensByUserName(userTwo.getUserId())))
            .containsExactly(userTwo.getUserId());
    }

    @Test
    public void clientOnlyTokenIsStoredWithoutSubject() throws Exception {
        String clientId = clientOne.getClientId();
        int before = TokenStoreTestUtils.countClientOnly(dataSource, clientId);

        OAuth2TestUtils.getClientAccessTokenViaClientCredentialsWithBasicAuth(
            mockMvc,
            clientId,
            clientOne.getClientSecret()
        );

        // no user: the subject column stays null, the client id is not used in its place
        assertThat(TokenStoreTestUtils.countClientOnly(dataSource, clientId)).isGreaterThan(before);
        assertThat(tokenStore.findTokensByUserName(clientId)).isEmpty();
    }

    @Test
    public void unknownOrNullSubject_returnsNoTokens() {
        assertThat(tokenStore.findTokensByUserName("no-such-subject")).isEmpty();
        assertThat(tokenStore.findTokensByUserName(null)).isEmpty();
    }

    @Test
    @WithMockUserAuthentication(username = USERNAME, realm = REALM_ONE)
    public void myAccessTokensAreThoseOfTheSubject() throws Exception {
        // tokens of the user with the same username in the other realm must stay out
        TokenStoreTestUtils.passwordGrant(mockMvc, clientTwo, userTwo);
        OAuth2TestUtils.getUserAccessTokenViaAuthCodeWithBasicAuth(
            mockMvc,
            clientOne.getClientId(),
            clientOne.getClientSecret()
        );

        TokenStoreTestUtils.restoreSecurityContext();
        Collection<AACOAuth2AccessToken> tokens = myUserManager.getMyAccessTokens();

        assertThat(TokenStoreTestUtils.subjects(tokens)).containsExactly(userOne.getUserId());
    }
}
