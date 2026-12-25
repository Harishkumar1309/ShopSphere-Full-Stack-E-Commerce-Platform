package com.cart.ecom_proj;

import com.cart.ecom_proj.model.Product;
import com.cart.ecom_proj.repo.ProductRepo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EcomProjApplicationTests {

	@Autowired
	private ProductRepo productRepo;

	@Autowired
	private TestRestTemplate restTemplate;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void contextLoads() {
	}

	@Test
	void seedsElectronicsCatalogWithSpecificationsAndModelSearch() {
		List<Product> products = productRepo.findAll();
		assertTrue(products.size() > 100);

		Product product = products.get(0);
		assertNotNull(product.getModel());
		assertNotNull(product.getSpecifications());
		assertTrue(product.getSpecifications().containsKey("size"));
		assertTrue(productRepo.searchProducts(product.getModel()).stream()
				.anyMatch(found -> found.getId() == product.getId()));
	}

	@Test
	void servesCatalogAndSearchOverHttp() throws Exception {
		ResponseEntity<String> catalogResponse =
				restTemplate.getForEntity("/api/products?page=0&size=20", String.class);
		assertTrue(catalogResponse.getStatusCode().is2xxSuccessful());
		JsonNode catalogPage = objectMapper.readTree(catalogResponse.getBody());
		assertNotNull(catalogPage);
		assertTrue(catalogPage.get("totalElements").asLong() > 100);
		assertEquals(20, catalogPage.get("content").size());
		JsonNode firstProduct = catalogPage.get("content").get(0);
		assertNotNull(firstProduct.get("specifications"));

		String model = firstProduct.get("model").asText();
		ResponseEntity<String> searchResponse = restTemplate.getForEntity(
				"/api/products/search?keyword={keyword}&page=0&size=20",
				String.class,
				model
		);
		assertTrue(searchResponse.getStatusCode().is2xxSuccessful());
		JsonNode searchPage = objectMapper.readTree(searchResponse.getBody());
		assertTrue(searchPage.get("content").size() >= 1);
		assertEquals(model, searchPage.get("content").get(0).get("model").asText());
	}

	@Test
	void unauthenticatedHttpRequestsDoNotCreateSessionsAndSpaCsrfWorksEndToEnd() throws Exception {
		ResponseEntity<String> missingProduct =
				restTemplate.getForEntity("/api/product/999999", String.class);
		assertEquals(HttpStatus.NOT_FOUND, missingProduct.getStatusCode());
		assertNoJsessionId(missingProduct.getHeaders());

		ResponseEntity<String> deniedAdmin =
				restTemplate.getForEntity("/api/admin/dashboard", String.class);
		assertEquals(HttpStatus.UNAUTHORIZED, deniedAdmin.getStatusCode());
		assertNoJsessionId(deniedAdmin.getHeaders());

		// Real HTTP SPA CSRF round-trip: fetch XSRF-TOKEN cookie, reject missing header, accept header token.
		ResponseEntity<String> csrfResponse =
				restTemplate.getForEntity("/api/auth/csrf", String.class);
		assertEquals(HttpStatus.OK, csrfResponse.getStatusCode());
		assertNoJsessionId(csrfResponse.getHeaders());
		String xsrfCookieHeader = csrfResponse.getHeaders().getOrEmpty(HttpHeaders.SET_COOKIE).stream()
				.filter(cookie -> cookie.startsWith("XSRF-TOKEN="))
				.findFirst()
				.orElseThrow();
		String xsrfValue = xsrfCookieHeader.substring("XSRF-TOKEN=".length()).split(";")[0];

		String registerBody = "{\"fullName\":\"Real Csrf\",\"email\":\""
				+ UUID.randomUUID()
				+ "@example.test\",\"password\":\"SecurePassphrase123!\"}";
		HttpHeaders missingCsrfHeaders = new HttpHeaders();
		missingCsrfHeaders.setContentType(MediaType.APPLICATION_JSON);
		ResponseEntity<String> forbidden = restTemplate.exchange(
				"/api/auth/register",
				HttpMethod.POST,
				new HttpEntity<>(registerBody, missingCsrfHeaders),
				String.class
		);
		assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());

		HttpHeaders validCsrfHeaders = new HttpHeaders();
		validCsrfHeaders.setContentType(MediaType.APPLICATION_JSON);
		validCsrfHeaders.add(HttpHeaders.COOKIE, "XSRF-TOKEN=" + xsrfValue);
		validCsrfHeaders.add("X-XSRF-TOKEN", xsrfValue);
		ResponseEntity<String> created = restTemplate.exchange(
				"/api/auth/register",
				HttpMethod.POST,
				new HttpEntity<>(registerBody, validCsrfHeaders),
				String.class
		);
		assertEquals(HttpStatus.CREATED, created.getStatusCode());
	}

	private static void assertNoJsessionId(HttpHeaders headers) {
		List<String> cookies = headers.getOrEmpty(HttpHeaders.SET_COOKIE);
		assertTrue(
				cookies.stream().noneMatch(cookie -> cookie.startsWith("JSESSIONID=")),
				"Unexpected JSESSIONID cookie emitted on unauthenticated request: " + cookies
		);
	}

}
