package pl.kurs.library.author;

import pl.kurs.library.book.BookResponse;
import pl.kurs.library.book.BookShortResponse;

import java.util.List;

public record AuthorResponse(
        Long id,
        String name,
        List<BookShortResponse> books

) {
    public static AuthorResponse from(Author author) {
        return new AuthorResponse(
                author.getId(),
                author.getName(),
                author.getBooks()
                        .stream()
                        .map(BookShortResponse::from)
                        .toList()
        );
    }
}
