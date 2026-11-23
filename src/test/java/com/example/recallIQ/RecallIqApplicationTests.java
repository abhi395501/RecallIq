package com.example.recallIQ;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import jakarta.servlet.http.Cookie;

import com.example.recallIQ.service.AnswerGenerator;
import com.example.recallIQ.service.PublicWorkspaceCleanup;
import com.example.recallIQ.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
		"spring.ai.openai.api-key=test",
		"recalliq.admin.username=test-admin",
		"recalliq.admin.password=test-password"
})
@AutoConfigureMockMvc
@Import(RecallIqApplicationTests.FunctionalTestConfiguration.class)
@Testcontainers
class RecallIqApplicationTests {

	@Container
	private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("pgvector/pgvector:pg16")
					.asCompatibleSubstituteFor("postgres"))
			.withDatabaseName("recalliq_test")
			.withUsername("recalliq_test")
			.withPassword("recalliq_test");

	@DynamicPropertySource
	static void configureTestDatabase(DynamicPropertyRegistry registry) {

		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private VectorStore vectorStore;

	@Autowired
	private PublicWorkspaceCleanup publicWorkspaceCleanup;

	@MockitoBean
	private AnswerGenerator answerGenerator;

	@TestConfiguration(proxyBeanMethods = false)
	static class FunctionalTestConfiguration {

		@Bean
		@Primary
		EmbeddingModel deterministicEmbeddingModel() {

			return new EmbeddingModel() {
				@Override
				public EmbeddingResponse call(EmbeddingRequest request) {

					List<Embedding> embeddings = IntStream
							.range(0, request.getInstructions().size())
							.mapToObj(index -> new Embedding(
									testEmbedding(
											request.getInstructions().get(index)),
									index))
							.toList();
					return new EmbeddingResponse(embeddings);
				}

				@Override
				public float[] embed(Document document) {

					return testEmbedding(document.getText());
				}
			};
		}
	}

	@Test
	void contextLoads() {
	}

	@Test
	void publicUploadLimitAndRagSearchStayInsideWorkspace() throws Exception {

		when(answerGenerator.generate(anyString(), anyString()))
				.thenReturn("Answer from this workspace");

		String workspaceToken = null;
		String otherWorkspaceToken = null;
		UUID workspaceId = null;
		UUID otherWorkspaceId = null;
		try {
			MvcResult created = mockMvc.perform(get("/api/session"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.role").value("PUBLIC"))
					.andReturn();
			workspaceToken = cookieToken(created);
			workspaceId = workspaceIdForToken(workspaceToken);

			MockMultipartFile firstFile = textFile("alpha.txt", "alpha technical notes");
			mockMvc.perform(multipart("/api/documents")
							.file(firstFile)
							.cookie(sessionCookie(workspaceToken)))
					.andExpect(status().isCreated())
					.andExpect(jsonPath("$.filename").value("alpha.txt"));

			assertEquals(1, documentCount(workspaceId));
			assertEquals(1, vectorCount(workspaceId));

			String question = "What do the alpha notes say?";
			mockMvc.perform(post("/api/rag/ask")
							.cookie(sessionCookie(workspaceToken))
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"question\":\"" + question + "\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.answer")
							.value("Answer from this workspace"));
			verify(answerGenerator).generate(eq(question),
					org.mockito.ArgumentMatchers.contains("alpha technical notes"));
			for (int index = 0; index < 19; index++) {
				mockMvc.perform(post("/api/rag/ask")
								.cookie(sessionCookie(workspaceToken))
								.contentType(MediaType.APPLICATION_JSON)
								.content("{\"question\":\"follow-up "
										+ index + "\"}"))
						.andExpect(status().isOk());
			}
			mockMvc.perform(post("/api/rag/ask")
							.cookie(sessionCookie(workspaceToken))
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"question\":\"question 21\"}"))
					.andExpect(status().isTooManyRequests())
					.andExpect(header().exists("Retry-After"));
			mockMvc.perform(post("/api/rag/ask")
							.cookie(sessionCookie(workspaceToken))
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"question\":\"question 22\"}"))
					.andExpect(status().isTooManyRequests());

			mockMvc.perform(multipart("/api/documents")
							.file(textFile("beta.txt", "beta technical notes"))
							.cookie(sessionCookie(workspaceToken)))
					.andExpect(status().isCreated());
			mockMvc.perform(multipart("/api/documents")
							.file(textFile("gamma.txt", "gamma technical notes"))
							.cookie(sessionCookie(workspaceToken)))
					.andExpect(status().isCreated());

			mockMvc.perform(multipart("/api/documents")
							.file(textFile("fourth.txt", "fourth notes"))
							.cookie(sessionCookie(workspaceToken)))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.error")
							.value("This demo workspace has reached its 3-file limit. "
									+ "Sign in as Admin to upload files to your private library."));

			mockMvc.perform(multipart("/api/documents")
							.file(new MockMultipartFile(
									"file",
									"too-large.txt",
									"text/plain",
									new byte[(int) WorkspaceService.MAX_FILE_SIZE_BYTES + 1]))
							.cookie(sessionCookie(workspaceToken)))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.error")
							.value(org.hamcrest.Matchers.containsString("10 MB")));

			MvcResult otherSession = mockMvc.perform(get("/api/session"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.documentCount").value(0))
					.andReturn();
			otherWorkspaceToken = cookieToken(otherSession);
			otherWorkspaceId = workspaceIdForToken(otherWorkspaceToken);

			mockMvc.perform(get("/api/documents")
							.cookie(sessionCookie(otherWorkspaceToken)))
					.andExpect(status().isOk())
					.andExpect(content().json("[]"));
			assertEquals(0, vectorCount(otherWorkspaceId));
		} finally {
			cleanupWorkspace(workspaceId);
			cleanupWorkspace(otherWorkspaceId);
			deleteSessionForToken(workspaceToken);
			deleteSessionForToken(otherWorkspaceToken);
		}
	}

	@Test
	void cleanupDeletesExpiredPublicWorkspaceDataAndRetainsAdminData() {

		UUID expiredWorkspaceId = UUID.randomUUID();
		String token = "cleanup-test-" + UUID.randomUUID();
		String hashedToken = hashToken(token);
		UUID adminDocumentId = UUID.randomUUID();
		String adminFilename = "admin-retained-" + adminDocumentId + ".txt";
		int adminVectorCount = vectorCount(WorkspaceService.ADMIN_WORKSPACE_ID);
		try {
			jdbcTemplate.update("""
					INSERT INTO recalliq_workspace (id, role, last_activity)
					VALUES (?, 'PUBLIC', CURRENT_TIMESTAMP - INTERVAL '25 hours')
					""",
					expiredWorkspaceId);
			jdbcTemplate.update("""
					INSERT INTO recalliq_workspace_session (token_hash, workspace_id)
					VALUES (?, ?)
					""",
					hashedToken,
					expiredWorkspaceId);
			jdbcTemplate.update("""
					INSERT INTO knowledge_document
					    (id, filename, content_type, size_bytes, chunk_count, workspace_id)
					VALUES (?, ?, 'text/plain', 1, 1, ?)
					""",
					UUID.randomUUID(),
					"expired-public.txt",
					expiredWorkspaceId);
			jdbcTemplate.update("""
					INSERT INTO knowledge_document
					    (id, filename, content_type, size_bytes, chunk_count, workspace_id)
					VALUES (?, ?, 'text/plain', 1, 1, ?)
					""",
					adminDocumentId,
					adminFilename,
					WorkspaceService.ADMIN_WORKSPACE_ID);

			vectorStore.add(List.of(new Document(
					"expired vector",
					Map.of("workspaceId", expiredWorkspaceId.toString()))));
			assertEquals(1, vectorCount(expiredWorkspaceId));

			publicWorkspaceCleanup.deleteExpiredWorkspaces();

			assertEquals(0, jdbcTemplate.queryForObject("""
					SELECT COUNT(*) FROM recalliq_workspace WHERE id = ?
					""",
					Integer.class,
					expiredWorkspaceId));
			assertEquals(0, jdbcTemplate.queryForObject("""
					SELECT COUNT(*) FROM recalliq_workspace_session WHERE token_hash = ?
					""",
					Integer.class,
					hashedToken));
			assertEquals(0, documentCount(expiredWorkspaceId));
			assertEquals(0, vectorCount(expiredWorkspaceId));
			assertEquals(1, jdbcTemplate.queryForObject("""
					SELECT COUNT(*) FROM knowledge_document WHERE id = ?
					""",
					Integer.class,
					adminDocumentId));
			assertEquals(adminVectorCount,
					vectorCount(WorkspaceService.ADMIN_WORKSPACE_ID));
		} finally {
			cleanupWorkspace(expiredWorkspaceId);
			jdbcTemplate.update(
					"DELETE FROM knowledge_document WHERE id = ?", adminDocumentId);
			jdbcTemplate.update(
					"DELETE FROM vector_store WHERE metadata ->> 'workspaceId' = ?",
					expiredWorkspaceId.toString());
		}
	}

	@Test
	void expiredAdminSessionFallsBackToPublicAndIsReaped() throws Exception {

		String expiredToken = "expired-admin-" + UUID.randomUUID();
		String expiredTokenHash = hashToken(expiredToken);
		jdbcTemplate.update("""
				INSERT INTO recalliq_workspace_session
				    (token_hash, workspace_id, created_at)
				VALUES (?, ?, CURRENT_TIMESTAMP - INTERVAL '13 hours')
				""",
				expiredTokenHash,
				WorkspaceService.ADMIN_WORKSPACE_ID);

		String newPublicToken = null;
		try {
			MvcResult result = mockMvc.perform(get("/api/session")
							.cookie(sessionCookie(expiredToken)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.role").value("PUBLIC"))
					.andReturn();
			newPublicToken = cookieToken(result);
			assertNotEquals(expiredToken, newPublicToken);

			publicWorkspaceCleanup.deleteExpiredWorkspaces();
			assertEquals(0, jdbcTemplate.queryForObject("""
					SELECT COUNT(*) FROM recalliq_workspace_session
					WHERE token_hash = ?
					""",
					Integer.class,
					expiredTokenHash));
		} finally {
			deleteWorkspaceForToken(newPublicToken);
			deleteSessionForToken(expiredToken);
		}
	}

	@Test
	void publicSessionCreationIsRateLimitedByClientIp() throws Exception {

		String clientAddress = "203.0.113."
				+ (10 + Math.floorMod(UUID.randomUUID().hashCode(), 200));
		List<String> tokens = new ArrayList<>();
		try {
			for (int attempt = 0; attempt < 20; attempt++) {
				MvcResult result = mockMvc.perform(get("/api/session")
								.with(request -> {
									request.setRemoteAddr(clientAddress);
									return request;
								}))
						.andExpect(status().isOk())
						.andReturn();
				tokens.add(cookieToken(result));
			}

			mockMvc.perform(get("/api/session")
							.with(request -> {
								request.setRemoteAddr(clientAddress);
								return request;
							}))
					.andExpect(status().isTooManyRequests())
					.andExpect(header().exists("Retry-After"));
		} finally {
			tokens.forEach(this::cleanupWorkspaceForToken);
		}
	}

	@Test
	void publicUploadsAreRateLimitedAcrossWorkspacesByClientIp()
			throws Exception {

		String clientAddress = "192.0.2."
				+ (10 + Math.floorMod(UUID.randomUUID().hashCode(), 200));
		List<String> tokens = new ArrayList<>();
		try {
			for (int upload = 0; upload < 10; upload++) {
				if (upload % WorkspaceService.PUBLIC_MAX_FILES == 0) {
					MvcResult session = mockMvc.perform(get("/api/session")
									.with(request -> {
										request.setRemoteAddr(clientAddress);
										return request;
									}))
							.andExpect(status().isOk())
							.andReturn();
					tokens.add(cookieToken(session));
				}

				mockMvc.perform(multipart("/api/documents")
								.file(textFile(
										"limited-" + upload + ".txt",
										"public upload limit " + upload))
								.cookie(sessionCookie(
										tokens.get(tokens.size() - 1)))
								.with(request -> {
									request.setRemoteAddr(clientAddress);
									return request;
								}))
						.andExpect(status().isCreated());
			}

			MvcResult nextSession = mockMvc.perform(get("/api/session")
							.with(request -> {
								request.setRemoteAddr(clientAddress);
								return request;
							}))
					.andExpect(status().isOk())
					.andReturn();
			tokens.add(cookieToken(nextSession));

			mockMvc.perform(multipart("/api/documents")
							.file(textFile("limited-11.txt", "blocked upload"))
							.cookie(sessionCookie(
									tokens.get(tokens.size() - 1)))
							.with(request -> {
								request.setRemoteAddr(clientAddress);
								return request;
							}))
					.andExpect(status().isTooManyRequests())
					.andExpect(header().exists("Retry-After"));
		} finally {
			tokens.forEach(this::cleanupWorkspaceForToken);
		}
	}

	@Test
	void adminLoginRateLimitPersistsFailedAttemptsAndReturnsRetryAfter()
			throws Exception {

		String clientAddress = "198.51.100."
				+ (10 + Math.floorMod(UUID.randomUUID().hashCode(), 200));
		for (int attempt = 0; attempt < 5; attempt++) {
			mockMvc.perform(post("/api/admin/login")
							.with(request -> {
								request.setRemoteAddr(clientAddress);
								return request;
							})
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"username":"test-admin","password":"wrong"}
									"""))
					.andExpect(status().isUnauthorized());
		}

		mockMvc.perform(post("/api/admin/login")
						.with(request -> {
							request.setRemoteAddr(clientAddress);
							return request;
						})
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"username":"test-admin","password":"test-password"}
								"""))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().exists("Retry-After"));
	}

	@Test
	void publicAndAdminSessionsCannotSeeEachOthersDocuments() throws Exception {

		UUID documentId = UUID.randomUUID();
		String filename = "workspace-isolation-" + documentId + ".txt";
		jdbcTemplate.update("""
				INSERT INTO knowledge_document
				    (id, filename, content_type, size_bytes, chunk_count, workspace_id)
				VALUES (?, ?, 'text/plain', 1, 1, ?)
				""",
				documentId,
				filename,
				com.example.recallIQ.service.WorkspaceService.ADMIN_WORKSPACE_ID);

		String publicToken = null;
		String secondPublicToken = null;
		String adminToken = null;
		String loggedOutPublicToken = null;
		try {
			MvcResult publicSession = mockMvc.perform(get("/api/session"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.role").value("PUBLIC"))
					.andExpect(jsonPath("$.maxFiles").value(3))
					.andReturn();
			publicToken = cookieToken(publicSession);

			MvcResult secondPublicSession = mockMvc.perform(get("/api/session"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.role").value("PUBLIC"))
					.andReturn();
			secondPublicToken = cookieToken(secondPublicSession);
			assertNotEquals(publicToken, secondPublicToken);

			mockMvc.perform(get("/api/documents")
							.cookie(sessionCookie(publicToken)))
					.andExpect(status().isOk())
					.andExpect(content().json("[]"));

			mockMvc.perform(post("/api/admin/logout")
							.cookie(sessionCookie(publicToken)))
					.andExpect(status().isUnauthorized());

			mockMvc.perform(post("/api/admin/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"username":"test-admin","password":"wrong-password"}
									"""))
					.andExpect(status().isUnauthorized());

			MvcResult adminLogin = mockMvc.perform(post("/api/admin/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{"username":"test-admin","password":"test-password"}
									"""))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.role").value("ADMIN"))
					.andReturn();
			adminToken = cookieToken(adminLogin);

			mockMvc.perform(get("/api/documents")
							.cookie(sessionCookie(adminToken)))
					.andExpect(status().isOk())
					.andExpect(content().string(containsString(filename)));

			MvcResult logout = mockMvc.perform(post("/api/admin/logout")
							.cookie(sessionCookie(adminToken)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.role").value("PUBLIC"))
					.andReturn();
			loggedOutPublicToken = cookieToken(logout);
			assertNotEquals(adminToken, loggedOutPublicToken);
		} finally {
			jdbcTemplate.update(
					"DELETE FROM knowledge_document WHERE id = ?", documentId);
			deleteWorkspaceForToken(publicToken);
			deleteWorkspaceForToken(secondPublicToken);
			deleteWorkspaceForToken(loggedOutPublicToken);
			deleteSessionForToken(adminToken);
		}
	}

	private Cookie sessionCookie(String token) {

		return new Cookie(
				com.example.recallIQ.service.WorkspaceService.COOKIE_NAME,
				token);
	}

	private String cookieToken(MvcResult result) {

		String cookieHeader = result.getResponse().getHeader("Set-Cookie");
		String cookiePrefix =
				com.example.recallIQ.service.WorkspaceService.COOKIE_NAME + "=";
		if (cookieHeader == null || !cookieHeader.startsWith(cookiePrefix)) {
			throw new AssertionError("Workspace session cookie was not set.");
		}
		return cookieHeader.substring(
				cookiePrefix.length(), cookieHeader.indexOf(';'));
	}

	private void deleteWorkspaceForToken(String token) {

		if (token == null) {
			return;
		}
		jdbcTemplate.update("""
				DELETE FROM recalliq_workspace
				WHERE id = (
				    SELECT workspace_id
				    FROM recalliq_workspace_session
				    WHERE token_hash = ?
				)
				""",
				hashToken(token));
	}

	private void cleanupWorkspaceForToken(String token) {

		if (token == null) {
			return;
		}
		List<UUID> workspaceIds = jdbcTemplate.queryForList("""
				SELECT workspace_id
				FROM recalliq_workspace_session
				WHERE token_hash = ?
				""",
				UUID.class,
				hashToken(token));
		if (!workspaceIds.isEmpty()) {
			cleanupWorkspace(workspaceIds.get(0));
		}
	}

	private void deleteSessionForToken(String token) {

		if (token != null) {
			jdbcTemplate.update(
					"DELETE FROM recalliq_workspace_session WHERE token_hash = ?",
					hashToken(token));
		}
	}

	private String hashToken(String token) {

		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
					.digest(token.getBytes(StandardCharsets.UTF_8));
			return Base64.getUrlEncoder().withoutPadding()
					.encodeToString(digest);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable.", exception);
		}
	}

	private MockMultipartFile textFile(String filename, String contents) {

		return new MockMultipartFile(
				"file",
				filename,
				"text/plain",
				contents.getBytes(StandardCharsets.UTF_8));
	}

	private static float[] testEmbedding(String text) {

		float[] embedding = new float[1536];
		embedding[0] = 1.0f;
		return embedding;
	}

	private UUID workspaceIdForToken(String token) {

		return jdbcTemplate.queryForObject("""
				SELECT workspace_id
				FROM recalliq_workspace_session
				WHERE token_hash = ?
				""",
				UUID.class,
				hashToken(token));
	}

	private int documentCount(UUID workspaceId) {

		return jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM knowledge_document WHERE workspace_id = ?
				""",
				Integer.class,
				workspaceId);
	}

	private int vectorCount(UUID workspaceId) {

		return jdbcTemplate.queryForObject("""
				SELECT COUNT(*)
				FROM vector_store
				WHERE metadata ->> 'workspaceId' = ?
				""",
				Integer.class,
				workspaceId.toString());
	}

	private void cleanupWorkspace(UUID workspaceId) {

		if (workspaceId == null) {
			return;
		}
		jdbcTemplate.update(
				"DELETE FROM vector_store WHERE metadata ->> 'workspaceId' = ?",
				workspaceId.toString());
		jdbcTemplate.update(
				"DELETE FROM knowledge_document WHERE workspace_id = ?",
				workspaceId);
		jdbcTemplate.update(
				"DELETE FROM recalliq_workspace WHERE id = ?",
				workspaceId);
	}
}
