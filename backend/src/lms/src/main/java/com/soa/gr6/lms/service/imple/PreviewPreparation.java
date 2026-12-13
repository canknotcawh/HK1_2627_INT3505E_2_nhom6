package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.domain.enums.BookFileKind;
import com.soa.gr6.lms.domain.enums.BookFileStatus;
import com.soa.gr6.lms.dto.PreviewPageSelection.Selection;
import com.soa.gr6.lms.repository.BookFileRepository;
import com.soa.gr6.lms.repository.BookRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;

@Service
public class PreviewPreparation {
    private static final Logger log = LoggerFactory.getLogger(PreviewPreparation.class);
    private final BookFileRepository files;
    private final BookRepository books;
    private final BookPreviewServiceImpl previews;
    private final BookPreviewForensicsStore storage;
    private final DevV6PreviewService v6;

    public PreviewPreparation(BookFileRepository files, BookRepository books, BookPreviewServiceImpl previews,
                              BookPreviewForensicsStore storage, DevV6PreviewService v6) {
        this.files = files;
        this.books = books;
        this.previews = previews;
        this.storage = storage;
        this.v6 = v6;
    }

    public record Uploaded(UUID bookId) {}

    @Async("previewPreparationExecutor")
    @TransactionalEventListener
    public void uploaded(Uploaded upload) {
        try {
            var master = activeMaster(upload.bookId());
            prepare(upload.bookId(), master.sha(), 1);
        } catch (Exception error) {
            log.warn("Unable to prepare first preview page for {}", upload.bookId(), error);
        }
    }

    private BookPreviewForensicsStore.Master activeMaster(UUID bookId) throws IOException {
        if (!books.existsById(bookId)) throw new IOException("Unknown preview book " + bookId);
        var file = files.findByBookIdAndKindAndStatus(bookId, BookFileKind.PREVIEW, BookFileStatus.ACTIVE);
        return previews.resolveMaster(bookId, file.orElse(null));
    }

    public void index(UUID bookId, Path pdf) throws IOException {
        var master = activeMaster(bookId);
        if (!master.sha().equals(BookPreviewForensicsStore.digest(pdf))) {
            throw new IOException("Input PDF differs from the active preview of " + bookId);
        }
        int rebuilt = 0;
        for (int page = 1; page <= master.pageCount(); page++) {
            if (prepare(bookId, master.sha(), page)) rebuilt++;
            if (page == 1 || page % 10 == 0 || page == master.pageCount()) {
                log.info("Preview index {} page={}/{} prepared={}", master.sha(), page, master.pageCount(), rebuilt);
            }
        }
    }

    private boolean prepare(UUID book, String sha, int page) throws IOException {
        var canonical = storage.canonical(book, sha, page, true);
        return v6.preparePage(new Selection(book, sha, page), canonical, true);
    }
}
