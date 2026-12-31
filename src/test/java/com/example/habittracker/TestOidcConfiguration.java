package com.example.habittracker;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

import java.util.Map;

@TestConfiguration(proxyBeanMethods = false)
class TestOidcConfiguration {

    @Bean
    ClientRegistrationRepository testClientRegistrationRepository() {
        ClientRegistration registration = ClientRegistration.withRegistrationId("cognito")
                .clientId("test-client-id")
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .scope("openid", "profile", "email")
                .authorizationUri("https://cognito.example.test/oauth2/authorize")
                .tokenUri("https://cognito.example.test/oauth2/token")
                .userInfoUri("https://cognito.example.test/oauth2/userInfo")
                .userNameAttributeName("sub")
                .jwkSetUri("https://cognito.example.test/oauth2/jwks")
                .providerConfigurationMetadata(Map.of("issuer", "https://cognito.example.test"))
                .clientName("Test Cognito")
                .build();
        return new InMemoryClientRegistrationRepository(registration);
    }
}
