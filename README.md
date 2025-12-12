# Javalin Books Application

## Lab 5 - Javalin Microframework

This project demonstrates the migration from Spring MVC to Javalin microframework, showcasing Javalin routing, middleware, exception handling, and manual dependency management.

## Project Overview

A web application for managing a catalog of books and comments, implemented using Javalin microframework:

- **Domain Layer**: Book and Comment domain models
- **Service Layer**: Business logic with validation (BookService, CommentService)
- **Repository Layer**: JDBC implementations for data access
- **Web Layer**: Javalin routes and handlers instead of Spring MVC controllers

## Technologies

- **Java**: 17
- **Javalin**: 6.1.0
- **Jetty**: Embedded HTTP server (included with Javalin)
- **H2 Database**: File-based database
- **Maven**: Build tool
- **Jackson**: JSON serialization
- **SLF4J**: Logging

## Project Structure

```
javalin-books-app/
├── pom.xml
├── src/main/java/sumdu/edu/ua/
│   ├── core/
│   │   ├── domain/                    # Domain models (Book, Comment, Page, PageRequest)
│   │   ├── port/                      # Repository interfaces
│   │   └── service/
│   │       ├── BookService.java       # Business logic with validation
│   │       └── CommentService.java    # Business logic with validation
│   ├── persistence/jdbc/
│   │   ├── JdbcBookRepository.java   # JDBC implementation
│   │   └── JdbcCommentRepository.java # JDBC implementation
│   └── web/
│       ├── JavalinBookApp.java        # Main Javalin application
│       └── http/                      # DTOs (ErrorResponse, CommentRequest, etc.)
├── src/main/resources/
│   ├── schema.sql                    # Database schema
│   └── initial-data.sql              # Initial test data
└── data/
    └── guest.mv.db                    # H2 database file
```

## Key Concepts Demonstrated

### 1. Javalin Architecture

**Javalin** is a lightweight microframework that provides:

- Simple routing API with lambda expressions
- Built-in Jetty server
- Automatic JSON serialization via Jackson
- Middleware support (before/after handlers)
- Global exception handling

**Javalin Application** structure:

```java
public class JavalinBookApp {
    private final DataSource dataSource;
    private final BookService bookService;
    private final CommentService commentService;

    public void start() {
        Javalin app = Javalin.create();
        // Configure routes, middleware, exception handlers
        app.start(8080);
    }
}
```

### 2. Manual Dependency Injection

Unlike Spring, Javalin requires manual dependency creation and wiring:

#### Old Approach (Spring MVC with DI)

```java
@RestController
public class BooksApiController {
    @Autowired
    private BookService bookService;  // Automatic injection
}
```

#### New Approach (Javalin with Manual Wiring)

```java
public class JavalinBookApp {
    private final BookService bookService;
    private final CommentService commentService;

    public JavalinBookApp() {
        // Manual dependency creation
        DataSource dataSource = createDataSource();
        CatalogRepositoryPort bookRepo = new JdbcBookRepository(dataSource);
        CommentRepositoryPort commentRepo = new JdbcCommentRepository(dataSource);

        this.bookService = new BookService(bookRepo);
        this.commentService = new CommentService(commentRepo);
    }
}
```

**Differences**:

- No automatic dependency injection
- Manual object creation and wiring
- Full control over dependency lifecycle
- Simpler, more explicit code

### 3. Request Routing

Javalin uses lambda expressions for routing HTTP requests:

#### Basic Routing

```java
app.get("/books", ctx -> {
    // Handle GET /books
    var result = bookRepo.search(null, pageRequest);
    ctx.json(result);
});
```

#### Path Parameters

```java
app.get("/books/{id}", ctx -> {
    long id = ctx.pathParamAsClass("id", Long.class).get();
    Book book = bookService.findById(id);
    ctx.json(book);
});
```

#### Query Parameters

```java
app.get("/books", ctx -> {
    int page = ctx.queryParamAsClass("page", Integer.class).getOrDefault(0);
    int size = ctx.queryParamAsClass("size", Integer.class).getOrDefault(10);
    String q = ctx.queryParam("q");
    // Use parameters...
});
```

#### Request Body

```java
app.post("/books", ctx -> {
    Book book = ctx.bodyAsClass(Book.class);
    Book saved = bookService.addBook(
        book.getTitle(),
        book.getAuthor(),
        book.getPubYear()
    );
    ctx.status(201).json(saved);
});
```

### 4. Context Object

The `Context` object provides access to request and response:

- **Path parameters**: `ctx.pathParam()`, `ctx.pathParamAsClass()`
- **Query parameters**: `ctx.queryParam()`, `ctx.queryParamAsClass()`
- **Request body**: `ctx.bodyAsClass()`
- **Response**: `ctx.json()`, `ctx.status()`, `ctx.result()`
- **Attributes**: `ctx.attribute()` for storing data between middleware and handlers

```java
app.get("/books/{id}", ctx -> {
    long id = ctx.pathParamAsClass("id", Long.class).get();
    String sort = ctx.queryParam("sort");
    Book book = ctx.bodyAsClass(Book.class);
    ctx.status(200).json(book);
});
```

### 5. Middleware

Javalin provides `before()` and `after()` handlers for middleware:

#### Before Handler

Executed before route handlers:

```java
app.before(ctx -> {
    long startTime = System.currentTimeMillis();
    ctx.attribute("startTime", startTime);
    log.info("{} {} from {}", ctx.method(), ctx.path(), ctx.ip());
});
```

#### After Handler

Executed after route handlers:

```java
app.after(ctx -> {
    Long startTime = ctx.attribute("startTime");
    if (startTime != null) {
        long duration = System.currentTimeMillis() - startTime;
        log.info("{} {} completed in {}ms", ctx.method(), ctx.path(), duration);
    }
});
```

**Use cases**:

- Request logging
- Performance measurement
- Authentication/authorization
- Request/response modification

### 6. Exception Handling

Javalin provides global exception handlers via `app.exception()`:

```java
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
```

**Benefits**:

- Centralized error handling
- Consistent error response format
- Automatic exception-to-HTTP status mapping

### 7. Role of Jetty

Javalin uses **Jetty** as an embedded HTTP server. Jetty is a lightweight, Java-based web server and servlet container that runs in the same process as the application.

#### What is Jetty?

Jetty is an open-source web server and servlet container that provides:

- **Embedded server capability**: Can run embedded in Java applications
- **Lightweight**: Small footprint compared to traditional application servers
- **Fast startup**: Quick initialization and deployment
- **HTTP/2 support**: Modern protocol support
- **WebSocket support**: Built-in WebSocket implementation

#### How Javalin Uses Jetty

In Javalin, Jetty is embedded and automatically configured:

```java
Javalin app = Javalin.create();
app.start(8080);  // Jetty starts on port 8080
```

**What happens when `app.start()` is called**:

1. Javalin creates an embedded Jetty server instance
2. Jetty binds to the specified port (8080 in this case)
3. Jetty handles all incoming HTTP requests
4. Requests are routed to Javalin handlers
5. Responses are sent back through Jetty

#### Advantages of Embedded Jetty

- **No separate server needed**: Unlike traditional deployments (Tomcat, WildFly), no separate application server is required
- **Simple deployment**: Just run the JAR file - everything is included
- **Easy testing**: Start and stop the server programmatically
- **Resource efficiency**: Lower memory footprint than standalone servers
- **Development simplicity**: No need to configure external servers

#### Comparison with Spring Boot

**Spring Boot** (default):

- Uses **Tomcat** as embedded server
- Can be configured to use Jetty or Undertow
- More configuration options

**Javalin**:

- Uses **Jetty** exclusively
- Simpler, more focused approach
- Less configuration overhead

#### Jetty in Production

For production deployments:

```java
Javalin app = Javalin.create(config -> {
    config.server(() -> {
        Server server = new Server(8080);
        // Configure Jetty server settings
        return server;
    });
});
```

However, for most use cases, the default Jetty configuration is sufficient.

### 8. Database Initialization

Unlike Spring Boot's automatic initialization, Javalin requires manual database setup:

```java
private void initializeDatabase() {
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

        // Load initial data if needed
        var rs = st.executeQuery("SELECT COUNT(*) FROM books");
        if (rs.next() && rs.getInt(1) == 0) {
            // Load initial-data.sql
        }
    }
}
```

## Configuration

### Programmatic Configuration

Javalin uses programmatic configuration instead of properties files:

```java
Javalin app = Javalin.create(config -> {
    // Configure CORS, static files, etc.
    config.plugins.enableCors(cors -> {
        cors.add(it -> it.anyHost());
    });
});

// Or simple configuration
Javalin app = Javalin.create();
app.start(8080);
```

### DataSource Configuration

```java
private DataSource createDataSource() {
    JdbcDataSource ds = new JdbcDataSource();
    ds.setURL("jdbc:h2:file:./data/guest;AUTO_SERVER=TRUE");
    ds.setUser("sa");
    ds.setPassword("");
    return ds;
}
```

## Running the Application

### Prerequisites

- Java 17 or higher
- Maven 3.x

### Build and Run

```bash
# Build the project
mvn clean package

# Run the application
mvn exec:java -Dexec.mainClass="sumdu.edu.ua.web.JavalinBookApp"
```

### Access the Application

- **REST API - List Books**: http://localhost:8080/books (returns JSON)
- **REST API - Get Book**: http://localhost:8080/books/{id} (returns JSON)
- **REST API - Create Book**: POST http://localhost:8080/books (JSON)
- **REST API - Add Comment**: POST http://localhost:8080/comments (JSON)

## Execution Results

**Screenshot 1: Application Startup**
![Application Startup](screenshots/01-startup.png)

**Screenshot 2: GET /books Request**
![GET /books](screenshots/02-get-books.png)

**Screenshot 3: GET /books/{id} Request**
![GET /books/{id}](screenshots/03-get-book-by-id.png)

**Screenshot 4: POST /books Request**
![POST /books](screenshots/04-post-book.png)

**Screenshot 5: POST /comments Request**
![POST /comments](screenshots/05-post-comment.png)

**Screenshot 6: Error Handling**
![Error Handling](screenshots/06-error-handling.png)

## Business Rules

Business logic is implemented in the `core` module:

1. **Book Validation** (BookService):

   - Title and author must not be empty
   - Publication year must be greater than 0
   - Book ID must be valid (greater than 0) for lookups

2. **Comment Validation** (CommentService):

   - Author and text must not be empty
   - Book ID must be valid (greater than 0)

3. **Comment Deletion Rule** (CommentService):
   - A comment can be deleted **only within 24 hours** from its creation
   - This rule is enforced in `CommentService.delete()` method
   - Violation throws `IllegalStateException`

## Comparison Table: Spring MVC vs Javalin

| Criterion                | Spring MVC / Spring Boot                              | Javalin                              |
| ------------------------ | ----------------------------------------------------- | ------------------------------------ |
| **Framework Type**       | Full-featured framework                               | Microframework                       |
| **Dependency Size**      | Large (many transitive dependencies)                  | Small (minimal dependencies)         |
| **Learning Curve**       | Steep, requires knowledge of many concepts            | Flat, simple API                     |
| **Configuration**        | Complex (XML, Java Config, Annotations, Properties)   | Minimal (programmatic configuration) |
| **Dependency Injection** | Built-in (Spring IoC Container)                       | Absent (manual dependency creation)  |
| **Routing**              | `@RequestMapping`, `@GetMapping`, `@PostMapping`      | `app.get()`, `app.post()`            |
| **Request Handling**     | Controller methods with parameters                    | Lambda expressions with Context      |
| **Middleware**           | Interceptors, Filters, AOP                            | `app.before()`, `app.after()`        |
| **Exception Handling**   | `@ExceptionHandler`, `@ControllerAdvice`              | `app.exception()`                    |
| **JSON Serialization**   | Automatic via Jackson (if configured)                 | Automatic via Jackson                |
| **Embedded Server**      | Tomcat (by default)                                   | Jetty                                |
| **Testing**              | Spring Test, MockMvc                                  | Javalin Test (lightweight)           |
| **Performance**          | High (optimized for large applications)               | Very high (minimal overhead)         |
| **WebSocket Support**    | Yes (via Spring WebSocket)                            | Yes (built-in)                       |
| **Template Support**     | Yes (Thymeleaf, JSP, Freemarker)                      | Yes (via plugins)                    |
| **Validation Support**   | `@Valid`, Bean Validation                             | Manual validation or libraries       |
| **Security Support**     | Spring Security (powerful but complex)                | Plugins or manual implementation     |
| **Transaction Support**  | `@Transactional`                                      | Manual management                    |
| **Multi-module Support** | Excellent (Spring Modules)                            | Basic (Java packages)                |
| **API Documentation**    | Swagger/OpenAPI (via SpringDoc)                       | Plugins or manual implementation     |
| **Deployment**           | JAR/WAR, support for various servers                  | JAR (embedded Jetty)                 |
| **When to Use**          | Large enterprise applications, complex business logic | Microservices, REST API, prototyping |

## Conclusions

### Differences Between Framework and Microframework

**Framework (Spring MVC)** is a comprehensive solution that provides:

- Full set of tools "out of the box"
- Automatic configuration and dependency injection
- Support for many technologies and integrations
- Standardized development approaches

**Microframework (Javalin)** is a minimalistic solution that:

- Provides only basic capabilities for web applications
- Requires manual dependency management
- Has a simple and clear API
- Minimizes overhead and complexity

### Advantages of Javalin

1. **Simplicity**: Minimal configuration, clear API
2. **Development Speed**: Quick creation of simple REST APIs
3. **Lightweight**: Small dependency size, fast startup
4. **Flexibility**: Full control over application structure
5. **Performance**: Minimal overhead, fast request processing
6. **Kotlin Support**: Native Kotlin support (if needed)

### Limitations of Javalin

1. **No DI**: Need to manually create and manage dependencies
2. **Less "out of the box"**: Many features need to be implemented independently
3. **Smaller Ecosystem**: Fewer ready-made solutions and integrations
4. **Validation**: Need to use external libraries or manual validation
5. **Security**: Need to independently implement authentication and authorization
6. **Transactions**: No automatic transaction support

### When to Choose Javalin?

Javalin is appropriate for:

- **Microservices**: Lightweight, fast services with minimal dependencies
- **REST API**: Simple APIs without complex business logic
- **Prototypes**: Quick MVP creation
- **Small Applications**: Projects where full Spring power is not needed
- **Educational Projects**: Easier to understand basic web development concepts

### When to Choose Spring MVC?

Spring MVC is appropriate for:

- **Large Enterprise Applications**: Complex business logic, many modules
- **Full-Stack Applications**: Need integration with many technologies
- **Team Projects**: Standardized approaches, easier to maintain
- **Applications with Security**: Need comprehensive security system
- **Applications with Transactions**: Complex database work, need transaction support

### Justification for Usage

**Frameworks** (like Spring) provide structure and standards that simplify development of complex applications, but add complexity and overhead. They are appropriate when:

- Project is large and complex
- Integration with many systems is needed
- Team is large and standards are needed
- Long-term support is needed

**Microframeworks** (like Javalin) provide a minimal set of tools that allow quickly creating simple applications with full control. They are appropriate when:

- Project is small or medium-sized
- Development speed is needed
- Performance and lightweight are important
- Developer wants full control over code

**Conclusion**: The choice between framework and microframework depends on specific project requirements. For complex enterprise applications, Spring is better suited; for simple REST APIs and microservices — Javalin. It is important to evaluate the trade-offs between simplicity and functionality.
