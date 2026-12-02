package pl.kurs.library.loan;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import pl.kurs.library.DatabaseCleaner.DatabaseCleaner;
import pl.kurs.library.author.AuthorRequest;
import pl.kurs.library.book.Book;
import pl.kurs.library.book.BookRepository;
import pl.kurs.library.book.BookRequest;
import pl.kurs.library.reader.Reader;
import pl.kurs.library.reader.ReaderRepository;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

//import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class LoanIT {

    private static final int MAX_LOANS_PER_READER = 3;

    private final MockMvc mockMvc;
    private final ObjectMapper objectMapper;
    private final DatabaseCleaner databaseCleaner;
    private final BookRepository bookRepository;
    private final LoanRepository loanRepository;
    private final ReaderRepository readerRepository;

    @Autowired
    public LoanIT(MockMvc mockMvc, ObjectMapper objectMapper, DatabaseCleaner databaseCleaner, BookRepository bookRepository, LoanRepository loanRepository, ReaderRepository readerRepository) {
        this.mockMvc = mockMvc;
        this.objectMapper = objectMapper;
        this.databaseCleaner = databaseCleaner;
        this.bookRepository = bookRepository;
        this.loanRepository = loanRepository;
        this.readerRepository = readerRepository;
    }

    @BeforeEach
    void cleanDatabase() {
        databaseCleaner.clean();
    }

    @Test
    void shouldNotChangeDatabaseWhenBorrowOverLimitAndReturn409() throws Exception {
        // given
        Long authorId = createAuthor("Henryk Sienkiewicz");
        Long bookId = createBook("Potop", "978-83-08-04151-8", 10, authorId);

        readerRepository.save(new Reader(null, "misio@o2.pl"));

        LoanRequest loanRequest = new LoanRequest(bookId, "misio@o2.pl");

        for (int i = 0; i < MAX_LOANS_PER_READER; i++) {

            mockMvc.perform(post("/loans")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(loanRequest)))
                    .andExpect(status().isCreated());
        }
        int copiesBefore = bookRepository.findById(bookId).orElseThrow().getAvailableCopies();
        long loansBefore = loanRepository.countByReaderEmail("misio@o2.pl");

        mockMvc.perform(post("/loans")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loanRequest)))
                .andDo(print())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").exists());

        int copiesAfter = bookRepository.findById(bookId).orElseThrow().getAvailableCopies();
        long loansAfter = loanRepository.countByReaderEmail("misio@o2.pl");

        assertThat(copiesAfter).isEqualTo(copiesBefore);
        assertThat(loansAfter).isEqualTo(loansBefore);
    }

    @Test
    void shouldPreventBorrowingLastCopyWhenTwoUsersTryAtTheSameTime() throws Exception {
        // given
        Long authorId = createAuthor("Stanislaw Lem");
        Long bookId = createBook("Solaris", "978-83-08-04907-1", 1, authorId);

        readerRepository.save(new Reader(null, "stasio1@o2.pl"));
        readerRepository.save(new Reader(null, "stasio2@o2.pl"));

        LoanRequest request1 = new LoanRequest(bookId, "stasio1@o2.pl");
        LoanRequest request2 = new LoanRequest(bookId, "stasio2@o2.pl");


        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch endLatch = new CountDownLatch(2);
        ExecutorService executorService = Executors.newFixedThreadPool(2);

        // when
        executorService.submit(() -> {
            try {
                startLatch.await();
                mockMvc.perform(post("/loans")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request1)));
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                endLatch.countDown();
            }
        });

        executorService.submit(() -> {
            try {
                startLatch.await();
                mockMvc.perform(post("/loans")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request2)));
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                endLatch.countDown();
            }
        });

        startLatch.countDown();
        endLatch.await(5, TimeUnit.SECONDS);
        executorService.shutdownNow();

        // then
        Book bookAfter = bookRepository.findById(bookId).orElseThrow();

        assertThat(bookAfter.getAvailableCopies()).isEqualTo(0);
        assertThat(loanRepository.count()).isEqualTo(1);
    }


    @Test
    void shouldPreventConcurrentBorrowingOverLimit() throws Exception {
        // given
        String readerEmail = "stasio1@o2.pl";

        readerRepository.save(new Reader(null, readerEmail));

        Long authorId = createAuthor("Henryk Sienkiewicz");
        Long bookId1 = createBook("Potop", "978-83-08-04151-8", 10, authorId);
        Long bookId2 = createBook("Ogniem i mieczem", "978-83-08-04151-9", 10, authorId);

        for (int i = 0; i < 2; i++) {
            Book book = bookRepository.findById(bookId1).orElseThrow();
            loanRepository.save(new Loan(book, readerEmail, LocalDate.now()));
        }

        long loansBefore = loanRepository.countByReaderEmail(readerEmail);
        assertThat(loansBefore).isEqualTo(2);

        // when
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch endLatch = new CountDownLatch(2);
        ExecutorService executorService = Executors.newFixedThreadPool(2);
        List<Integer> statuses = Collections.synchronizedList(new ArrayList<>());

        executorService.submit(() -> {
            try {
                startLatch.await();
                MvcResult result = mockMvc.perform(post("/loans")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new LoanRequest(bookId1, readerEmail))))
                        .andReturn();
                statuses.add(result.getResponse().getStatus());
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                endLatch.countDown();
            }
        });

        executorService.submit(() -> {
            try {
                startLatch.await();
                MvcResult result = mockMvc.perform(post("/loans")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new LoanRequest(bookId2, readerEmail))))
                        .andReturn();
                statuses.add(result.getResponse().getStatus());
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                endLatch.countDown();
            }
        });

        startLatch.countDown();
        endLatch.await(5, TimeUnit.SECONDS);
        executorService.shutdownNow();

        // then
        assertThat(statuses.contains(201)).isTrue();
        assertThat(statuses.contains(409)).isTrue();
        long loansAfter = loanRepository.countByReaderEmail(readerEmail);
        assertThat(loansAfter).isEqualTo(3);

    }

    private Long createBook(String title, String isbn, int copies, Long authorId) throws Exception {
        BookRequest request = new BookRequest(title, isbn, copies, authorId);
        MvcResult result = mockMvc.perform(post("/books")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id").asLong();
    }

    private Long createAuthor(String name) throws Exception {
        AuthorRequest request = new AuthorRequest(name);
        MvcResult result = mockMvc.perform(post("/authors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id").asLong();
    }
}
