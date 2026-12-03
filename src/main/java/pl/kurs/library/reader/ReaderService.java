package pl.kurs.library.reader;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ReaderService {

    private final ReaderRepository readerRepository;

    public ReaderService(ReaderRepository readerRepository) {
        this.readerRepository = readerRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void ensureExists(String email) {
        if (!readerRepository.existsByEmail(email)) {
            try {
                readerRepository.saveAndFlush(new Reader(null, email));
            } catch (DataIntegrityViolationException ex) {
                if (!ex.getMostSpecificCause().getMessage().contains("uk_reader_email")) {
                    throw ex;
                }
            }
        }
    }
}
