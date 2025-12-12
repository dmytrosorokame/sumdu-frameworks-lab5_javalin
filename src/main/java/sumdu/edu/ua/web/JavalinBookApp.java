package sumdu.edu.ua.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.javalin.Javalin;
import io.javalin.json.JavalinJackson;
import org.h2.jdbcx.JdbcDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sumdu.edu.ua.core.domain.Book;
import sumdu.edu.ua.core.domain.PageRequest;
import sumdu.edu.ua.core.port.CatalogRepositoryPort;
import sumdu.edu.ua.core.port.CommentRepositoryPort;
import sumdu.edu.ua.core.service.BookService;
import sumdu.edu.ua.core.service.CommentService;
import sumdu.edu.ua.persistence.jdbc.JdbcBookRepository;
import sumdu.edu.ua.persistence.jdbc.JdbcCommentRepository;
import sumdu.edu.ua.web.http.BookWithCommentsResponse;
import sumdu.edu.ua.web.http.CommentRequest;
import sumdu.edu.ua.web.http.ErrorResponse;

import javax.sql.DataSource;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;

/**
 * Main application class for Javalin-based REST service.
 * Replaces Spring Boot with Javalin microframework.
 */
public class JavalinBookApp {
    private static final Logger log = LoggerFactory.getLogger(JavalinBookApp.class);
    private static final int PORT = 8080;
    
    private final DataSource dataSource;
    private final BookService bookService;
    private final CommentService commentService;
    private final CatalogRepositoryPort bookRepo;
    private final CommentRepositoryPort commentRepo;

    public JavalinBookApp() {
        // Initialize DataSource
        this.dataSource = createDataSource();
        
        // Initialize database schema and data
        initializeDatabase();
        
        // Initialize repositories (manually wire dependencies)
        this.bookRepo = new JdbcBookRepository(dataSource);
        this.commentRepo = new JdbcCommentRepository(dataSource);
        
        // Initialize services
        this.bookService = new BookService(bookRepo);
        this.commentService = new CommentService(commentRepo);
    }

    private DataSource createDataSource() {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:file:./data/guest;AUTO_SERVER=TRUE");
        ds.setUser("sa");
        ds.setPassword("");
        return ds;
    }

    private void initializeDatabase() {
        log.info("Initializing database schema...");
        
        try (Connection c = dataSource.getConnection();
             Statement st = c.createStatement()) {

            // Load schema.sql
            try (InputStream in = getClass().getClassLoader()
                    .getResourceAsStream("schema.sql")) {
                if (in != null) {
                    String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    for (String cmd : sql.split(";")) {
                        if (!cmd.isBlank()) {
                            st.execute(cmd);
                        }
                    }
                }
            }

            // Check if data exists, if not load initial data
            var rs = st.executeQuery("SELECT COUNT(*) FROM books");
            if (rs.next() && rs.getInt(1) == 0) {
                log.info("Loading initial data...");
                try (InputStream in = getClass().getClassLoader()
                        .getResourceAsStream("initial-data.sql")) {
                    if (in != null) {
                        String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                        for (String cmd : sql.split(";")) {
                            String trimmed = cmd.trim();
                            if (!trimmed.isBlank() && !trimmed.startsWith("--")) {
                                st.execute(trimmed);
                            }
                        }
                    }
                }
            }
            
            log.info("Database initialization completed successfully.");
        } catch (Exception e) {
            log.error("Database initialization failed", e);
            throw new RuntimeException("DB schema init failed", e);
        }
    }

    public void start() {
        // Configure Jackson to support Java 8 date/time types
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        
        Javalin app = Javalin.create(config -> {
            config.jsonMapper(new JavalinJackson(objectMapper, false));
        });

        // Middleware: Logging and request timing
        app.before(ctx -> {
            long startTime = System.currentTimeMillis();
            ctx.attribute("startTime", startTime);
            log.info("{} {} from {}", ctx.method(), ctx.path(), ctx.ip());
        });

        app.after(ctx -> {
            Long startTime = ctx.attribute("startTime");
            if (startTime != null) {
                long duration = System.currentTimeMillis() - startTime;
                log.info("{} {} completed in {}ms", ctx.method(), ctx.path(), duration);
            }
        });

        // Exception handling
        app.exception(Exception.class, (e, ctx) -> {
            log.error("Unhandled exception for {} {}", ctx.method(), ctx.path(), e);
            ErrorResponse error = new ErrorResponse(
                500,
                "Internal Server Error",
                "An unexpected error occurred: " + e.getMessage(),
                ctx.path()
            );
            ctx.status(500).json(error);
        });

        app.exception(IllegalArgumentException.class, (e, ctx) -> {
            log.warn("Bad request: {}", e.getMessage());
            ErrorResponse error = new ErrorResponse(
                400,
                "Bad Request",
                e.getMessage(),
                ctx.path()
            );
            ctx.status(400).json(error);
        });

        // Routes

        // GET /books - List books with pagination, search, and sorting
        app.get("/books", ctx -> {
            int page = ctx.queryParamAsClass("page", Integer.class).getOrDefault(0);
            int size = ctx.queryParamAsClass("size", Integer.class).getOrDefault(10);
            String q = ctx.queryParam("q");
            String sort = ctx.queryParam("sort");

            if (page < 0) {
                ctx.status(400).json(new ErrorResponse(
                    400,
                    "Bad Request",
                    "page must be >= 0",
                    "/books"
                ));
                return;
            }
            if (size <= 0 || size > 100) {
                ctx.status(400).json(new ErrorResponse(
                    400,
                    "Bad Request",
                    "size must be between 1 and 100",
                    "/books"
                ));
                return;
            }

            try {
                PageRequest pageRequest = new PageRequest(page, size, sort, true);
                var result = bookRepo.search(q, pageRequest);
                ctx.json(result);
            } catch (Exception e) {
                log.error("DB error while GET /books", e);
                ctx.status(500).json(new ErrorResponse(
                    500,
                    "Internal Server Error",
                    "DB error",
                    "/books"
                ));
            }
        });

        // GET /books/{id} - Get book by ID with comments
        app.get("/books/{id}", ctx -> {
            long id = ctx.pathParamAsClass("id", Long.class).get();

            try {
                Book book = bookService.findById(id);
                if (book == null) {
                    ctx.status(404).json(new ErrorResponse(
                        404,
                        "Not Found",
                        "Book not found with id: " + id,
                        "/books/" + id
                    ));
                    return;
                }

                var pageRequest = new PageRequest(0, 1000);
                var commentsPage = commentRepo.list(id, null, null, pageRequest);
                
                var response = new BookWithCommentsResponse(book, commentsPage.getItems());
                ctx.json(response);
            } catch (IllegalArgumentException e) {
                log.warn("Bad request: {}", e.getMessage());
                ctx.status(400).json(new ErrorResponse(
                    400,
                    "Bad Request",
                    e.getMessage(),
                    "/books/" + id
                ));
            } catch (Exception e) {
                log.error("DB error while GET /books/{}", id, e);
                ctx.status(500).json(new ErrorResponse(
                    500,
                    "Internal Server Error",
                    "DB error",
                    "/books/" + id
                ));
            }
        });

        // POST /books - Create a new book
        app.post("/books", ctx -> {
            try {
                Book book = ctx.bodyAsClass(Book.class);
                Book saved = bookService.addBook(
                    book.getTitle(),
                    book.getAuthor(),
                    book.getPubYear()
                );
                ctx.status(201).json(saved);
            } catch (IllegalArgumentException e) {
                log.warn("Bad request: {}", e.getMessage());
                ctx.status(400).json(new ErrorResponse(
                    400,
                    "Bad Request",
                    e.getMessage(),
                    "/books"
                ));
            } catch (Exception e) {
                log.error("DB error while POST /books", e);
                ctx.status(500).json(new ErrorResponse(
                    500,
                    "Internal Server Error",
                    "DB error",
                    "/books"
                ));
            }
        });

        // POST /comments - Add a comment to a book
        app.post("/comments", ctx -> {
            try {
                CommentRequest request = ctx.bodyAsClass(CommentRequest.class);
                
                var book = bookService.findById(request.getBookId());
                if (book == null) {
                    ctx.status(404).json(new ErrorResponse(
                        404,
                        "Not Found",
                        "Book not found with id: " + request.getBookId(),
                        "/comments"
                    ));
                    return;
                }

                commentService.addComment(request.getBookId(), request.getAuthor(), request.getText());

                ctx.status(201).json(new CommentRequest(
                    request.getBookId(),
                    request.getAuthor(),
                    request.getText()
                ));
            } catch (IllegalArgumentException e) {
                log.warn("Bad request: {}", e.getMessage());
                ctx.status(400).json(new ErrorResponse(
                    400,
                    "Bad Request",
                    e.getMessage(),
                    "/comments"
                ));
            } catch (Exception e) {
                log.error("DB error while POST /comments", e);
                ctx.status(500).json(new ErrorResponse(
                    500,
                    "Internal Server Error",
                    "DB error",
                    "/comments"
                ));
            }
        });

        app.start(PORT);
        log.info("\n=== Javalin Books Application Started ===");
        log.info("Application URL: http://localhost:{}/books", PORT);
        log.info("API URL: http://localhost:{}/books\n", PORT);
    }

    public static void main(String[] args) {
        new JavalinBookApp().start();
    }
}

