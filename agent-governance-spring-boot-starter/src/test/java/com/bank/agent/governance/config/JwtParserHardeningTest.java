package com.bank.agent.governance.config;

import com.bank.agent.governance.context.AgentContext;
import com.bank.agent.governance.context.DefaultJwtTokenParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class JwtParserHardeningTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    private GovernanceProperties.Auth props(String issuer, String audience) {
        GovernanceProperties.Auth auth = new GovernanceProperties.Auth();
        auth.setEnabled(true);
        auth.setSecret(SECRET);
        auth.setIssuer(issuer);
        auth.setAudience(audience);
        auth.setClockSkewSeconds(60);
        return auth;
    }

    private String token(String issuer, String audience) {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        var builder = Jwts.builder()
                .subject("u1")
                .claim("tenantId", "tenant-a")
                .claim("roles", "QC")
                .issuer(issuer)
                .signWith(key);
        if (audience != null) {
            builder.audience().add(audience).and();
        }
        return builder.compact();
    }

    private MockHttpServletRequest request(String jwt) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Authorization", "Bearer " + jwt);
        return req;
    }

    @Test
    void validIssuerAndAudiencePasses() {
        DefaultJwtTokenParser parser = new DefaultJwtTokenParser(props("bank-gateway", "agent-api"));
        AgentContext ctx = parser.parse(request(token("bank-gateway", "agent-api")));
        assertNotNull(ctx);
        assertEquals("tenant-a", ctx.tenantId());
        assertEquals("u1", ctx.userId());
        assertEquals(java.util.List.of("QC"), ctx.roles());
    }

    @Test
    void wrongIssuerIsRejected() {
        DefaultJwtTokenParser parser = new DefaultJwtTokenParser(props("bank-gateway", "agent-api"));
        assertNull(parser.parse(request(token("evil-gateway", "agent-api"))));
    }

    @Test
    void wrongAudienceIsRejected() {
        DefaultJwtTokenParser parser = new DefaultJwtTokenParser(props("bank-gateway", "agent-api"));
        assertNull(parser.parse(request(token("bank-gateway", "another-audience"))));
    }

    @Test
    void missingAudienceIsRejectedWhenConfigured() {
        DefaultJwtTokenParser parser = new DefaultJwtTokenParser(props("bank-gateway", "agent-api"));
        assertNull(parser.parse(request(token("bank-gateway", null))));
    }
}
