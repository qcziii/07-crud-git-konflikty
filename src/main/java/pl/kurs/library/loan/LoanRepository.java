package pl.kurs.library.loan;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LoanRepository extends JpaRepository<Loan, Long> {

    List<Loan> findByReaderEmail(String readerEmail);

    long countByReaderEmail(String readerEmail);

    @Query(value = """
        SELECT COUNT(l)
        FROM Loan l
        WHERE l.book.id = :bookId
        """)
    long countLoansByBook(@Param("bookId") Long bookId);
}
