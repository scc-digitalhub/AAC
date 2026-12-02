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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.smartcommunitylab.aac.bootstrap.BootstrapConfig;
import it.smartcommunitylab.aac.dto.RealmConfig;
import it.smartcommunitylab.aac.oauth.AACOAuth2AccessToken;
import it.smartcommunitylab.aac.oauth.OAuth2ConfigUtils;
import it.smartcommunitylab.aac.oauth.OAuth2TestConfig;
import it.smartcommunitylab.aac.oauth.OAuth2TestConfig.UserRegistration;
import it.smartcommunitylab.aac.oauth.endpoint.TokenEndpoint;
import it.smartcommunitylab.aac.oauth.model.ClientRegistration;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.common.OAuth2AccessToken;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/*
 * Helpers for token store tests: pick the bootstrap config of a realm,
 * issue user tokens via password grant and inspect the stored rows:
 * the user_name column holds the subject id.
 */
public class TokenStoreTestUtils {

    public static final String ACCESS_TOKEN_TABLE = "oauth_access_token";
    public static final String REFRESH_TOKEN_TABLE = "oauth_refresh_token";

    private TokenStoreTestUtils() {}

    public static OAuth2TestConfig realm(BootstrapConfig config, String slug) {
        RealmConfig rc = config
            .getRealms()
            .stream()
            .filter(r -> r.getRealm() != null && slug.equals(r.getRealm().getSlug()))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("missing realm " + slug));
        return OAuth2ConfigUtils.with(rc);
    }

    /*
     * Rows of a token table bound to the given value of the user_name column
     */
    public static int countBySubject(DataSource dataSource, String table, String subject) {
        String sql = "select count(*) from " + table + " where user_name = ?";
        Integer count = new JdbcTemplate(dataSource).queryForObject(sql, Integer.class, subject);
        return count == null ? 0 : count;
    }

    /*
     * Access tokens of a client stored with no subject (client only)
     */
    public static int countClientOnly(DataSource dataSource, String clientId) {
        String sql = "select count(*) from " + ACCESS_TOKEN_TABLE + " where client_id = ? and user_name is null";
        Integer count = new JdbcTemplate(dataSource).queryForObject(sql, Integer.class, clientId);
        return count == null ? 0 : count;
    }

    /*
     * Subjects written inside the tokens, to compare with the lookup key
     */
    public static Set<String> subjects(Collection<? extends OAuth2AccessToken> tokens) {
        return tokens
            .stream()
            .filter(t -> t instanceof AACOAuth2AccessToken)
            .map(t -> ((AACOAuth2AccessToken) t).getSubject())
            .collect(Collectors.toSet());
    }

    /*
     * Issue a user access token with the resource owner password grant
     */
    public static void passwordGrant(MockMvc mockMvc, ClientRegistration client, UserRegistration user)
        throws Exception {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add(OAuth2ParameterNames.GRANT_TYPE, AuthorizationGrantType.PASSWORD.getValue());
        params.add(OAuth2ParameterNames.USERNAME, user.getUsername());
        params.add(OAuth2ParameterNames.PASSWORD, user.getPassword());
        params.add(OAuth2ParameterNames.SCOPE, "");

        mockMvc
            .perform(
                MockMvcRequestBuilders
                    .post(TokenEndpoint.TOKEN_URL)
                    .with(httpBasic(client.getClientId(), client.getClientSecret()))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .params(params)
            )
            .andExpect(status().isOk());
    }

    /*
     * Requests clear the security context: put back the mock user one
     * before calling a manager directly
     */
    public static void restoreSecurityContext() {
        SecurityContextHolder.setContext(TestSecurityContextHolder.getContext());
    }
}
