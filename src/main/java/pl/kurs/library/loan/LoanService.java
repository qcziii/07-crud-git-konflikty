package pl.kurs.library.loan;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pl.kurs.library.book.Book;
import pl.kurs.library.book.BookService;

import java.time.LocalDate;
import java.util.List;

@Service
public class LoanService {

    private static final int MAX_LOANS_PER_READER = 3;

    private final LoanRepository loanRepository;
    private final BookService bookService;

    public LoanService(LoanRepository loanRepository, BookService bookService) {
        this.loanRepository = loanRepository;
        this.bookService = bookService;
    }

    public List<LoanResponse> findByReader(String readerEmail) {
        return loanRepository.findByReaderEmail(readerEmail)
                .stream()
                .map(LoanResponse::from)
                .toList();
    }

    @Transactional(rollbackFor = LoanLimitExceededException.class,
            isolation = Isolation.SERIALIZABLE)
    public LoanResponse borrow(Long bookId, String readerEmail) {

        Book book = bookService.findById(bookId);

        if (loanRepository.countByReaderEmail(readerEmail) >= MAX_LOANS_PER_READER) {
            throw new LoanLimitExceededException(readerEmail, MAX_LOANS_PER_READER);
        }
        if (book.getAvailableCopies() == 0) {
            throw new NoAvailableCopiesException("Brak wolnych egzemplarzy książki " + book.getTitle());
        }

        book.setAvailableCopies(book.getAvailableCopies() - 1);
        Loan loan = new Loan(book, readerEmail, LocalDate.now());
        return LoanResponse.from(loanRepository.save(loan));


    }

    @Transactional
    public void giveBack(Long loanId) {
        Loan loan = loanRepository.findById(loanId).orElseThrow(() -> new LoanNotFoundException("Loan does not exist"));
        Book book = loan.getBook();
        book.setAvailableCopies(book.getAvailableCopies() + 1);
        loanRepository.delete(loan);
    }
}
