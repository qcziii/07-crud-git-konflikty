package pl.kurs.library.loan;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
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
import tools.jackson.databind.ObjectMapper;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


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

    @Autowired
    public LoanIT(MockMvc mockMvc, ObjectMapper objectMapper, DatabaseCleaner databaseCleaner, BookRepository bookRepository, LoanRepository loanRepository) {
        this.mockMvc = mockMvc;
        this.objectMapper = objectMapper;
        this.databaseCleaner = databaseCleaner;
        this.bookRepository = bookRepository;
        this.loanRepository = loanRepository;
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
        assertThat(endLatch.await(5, TimeUnit.SECONDS)).isTrue();
        executorService.shutdownNow();

        // then
        Book bookAfter = bookRepository.findById(bookId).orElseThrow();

        assertThat(bookAfter.getAvailableCopies()).isEqualTo(0);
        assertThat(loanRepository.count()).isEqualTo(1);
    }

    @Test
    @RepeatedTest(20)
    void shouldReturnCorrectNumberOfAvailableCopiesWhenLoanAndGiveBackAtTheSameTime() throws Exception {
        // given
        Long authorId = createAuthor("Henryk Sienkiewicz");
        Long bookId = createBook("Ogniem i mieczem", "978-83-08-04907-1", 3, authorId);
        String readerEmail = "stasio@o2.pl";
        LoanRequest request = new LoanRequest(bookId, "stasio@o2.pl");

        int copiesBefore = bookRepository.findById(bookId).orElseThrow().getAvailableCopies();
        assertThat(copiesBefore).isEqualTo(3);

        MvcResult result = mockMvc.perform(post("/loans")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andDo(print())
                .andExpect(status().isCreated())
                .andReturn();


        Long loanId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch endLatch = new CountDownLatch(2);
        ExecutorService executorService = Executors.newFixedThreadPool(2);

        //when
        executorService.submit(() -> {
            try {
                startLatch.await();
                mockMvc.perform(delete("/loans/{id}", loanId)).andDo(print()).andExpect(status().isNoContent());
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
                        .content(objectMapper.writeValueAsString(request)));
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                endLatch.countDown();
            }
        });

        startLatch.countDown();
        assertThat(endLatch.await(5, TimeUnit.SECONDS)).isTrue();
        executorService.shutdownNow();

        //then
        Book bookAfter = bookRepository.findById(bookId).orElseThrow();
        long loansAfter = loanRepository.countByReaderEmail(readerEmail);
        assertThat(bookAfter.getAvailableCopies() + loansAfter).isEqualTo(copiesBefore);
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
