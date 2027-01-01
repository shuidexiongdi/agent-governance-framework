package com.bank.agent.governance.config;

import com.bank.agent.governance.context.JwtTokenParser;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AuthDisabledParserTest {

    @Test
    void authDisabledDoesNotRequireJwtSecret() {
        GovernanceProperties props = new GovernanceProperties();
        props.getAuth().setEnabled(false);
        props.getAuth().setSecret("");
        JwtTokenParser parser = assertDoesNotThrow(
                () -> new GovernanceAutoConfiguration().jwtTokenParser(props));
        assertNotNull(parser);
        assertNull(parser.parse(new MockHttpServletRequest()));
    }

    @Test
    void authEnabledStillFailsFastOnShortSecret() {
        GovernanceProperties props = new GovernanceProperties();
        props.getAuth().setEnabled(true);
        props.getAuth().setSecret("too-short");
        assertThrows(IllegalArgumentException.class,
                () -> new GovernanceAutoConfiguration().jwtTokenParser(props));
    }
}
