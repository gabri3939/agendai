package com.agendai.support;


import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Simula um navegador sobre o MockMvc (cadeia de filtros REAL do Spring
 * Security): guarda cookies entre requisições e envia o header X-XSRF-TOKEN
 * com o valor do cookie XSRF-TOKEN, como o SPA fará.
 */
public class WebClient {

    private final MockMvc mvc;
    private final ObjectMapper mapper;
    private final Map<String, Cookie> cookies = new LinkedHashMap<>();
    private String ip = "198.51.100.10";
    private boolean sendCsrfHeader = true;

    public WebClient(MockMvc mvc, ObjectMapper mapper) {
        this.mvc = mvc;
        this.mapper = mapper;
    }

    public WebClient fromIp(String ip) {
        this.ip = ip;
        return this;
    }

    public WebClient withoutCsrfHeader() {
        this.sendCsrfHeader = false;
        return this;
    }

    /** Obtém o cookie CSRF, como o SPA faz ao carregar. */
    public WebClient init() {
        get("/api/v1/auth/csrf");
        return this;
    }

    public Response get(String path) {
        return perform(MockMvcRequestBuilders.get(path));
    }

    public Response post(String path, Object body) {
        return perform(withJson(MockMvcRequestBuilders.post(path), body));
    }

    public Response post(String path) {
        return perform(MockMvcRequestBuilders.post(path));
    }

    public Response put(String path, Object body) {
        return perform(withJson(MockMvcRequestBuilders.put(path), body));
    }

    public Response delete(String path) {
        return perform(MockMvcRequestBuilders.delete(path));
    }

    public Response post(String path, Object body, Map<String, String> headers) {
        MockHttpServletRequestBuilder b = withJson(MockMvcRequestBuilders.post(path), body);
        headers.forEach(b::header);
        return perform(b);
    }

    public Response postRaw(String path, String json) {
        return perform(MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    public String cookie(String name) {
        Cookie c = cookies.get(name);
        return c == null ? null : c.getValue();
    }

    public void setCookie(String name, String value) {
        cookies.put(name, new Cookie(name, value));
    }

    public void removeCookie(String name) {
        cookies.remove(name);
    }

    private MockHttpServletRequestBuilder withJson(MockHttpServletRequestBuilder b, Object body) {
        try {
            return b.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsBytes(body));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Response perform(MockHttpServletRequestBuilder b) {
        if (!cookies.isEmpty()) {
            b.cookie(cookies.values().toArray(Cookie[]::new));
        }
        Cookie xsrf = cookies.get("XSRF-TOKEN");
        if (sendCsrfHeader && xsrf != null) {
            b.header("X-XSRF-TOKEN", xsrf.getValue());
        }
        b.header("User-Agent", "AgendAI-Test/1.0");
        b.with(req -> {
            req.setRemoteAddr(ip);
            return req;
        });
        try {
            MvcResult result = mvc.perform(b).andReturn();
            for (Cookie c : result.getResponse().getCookies()) {
                if (c.getMaxAge() == 0) {
                    cookies.remove(c.getName());
                } else {
                    cookies.put(c.getName(), c);
                }
            }
            return new Response(result, mapper);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public record Response(MvcResult result, ObjectMapper mapper) {
        public int status() {
            return result.getResponse().getStatus();
        }

        public String body() {
            try {
                return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        public JsonNode json() {
            try {
                return mapper.readTree(body());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        public String code() {
            return json().path("code").asText(null);
        }

        public java.util.List<String> setCookieHeaders() {
            return result.getResponse().getHeaders("Set-Cookie");
        }

        public String header(String name) {
            return result.getResponse().getHeader(name);
        }
    }
}
