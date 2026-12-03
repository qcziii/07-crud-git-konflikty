package pl.kurs.library.book;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;
import pl.kurs.library.author.Author;

@Getter
@Entity
@Table(uniqueConstraints = @UniqueConstraint(name = "uk_book_isbn", columnNames = "isbn"))
public class Book {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Setter
    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String isbn;

    @Setter
    private int availableCopies;

    @ManyToOne(optional = false)
    private Author author;

    protected Book() {
    }

    public Book(String title, String isbn, int availableCopies, Author author) {
        this.title = title;
        this.isbn = isbn;
        this.availableCopies = availableCopies;
        this.author = author;
    }

}
