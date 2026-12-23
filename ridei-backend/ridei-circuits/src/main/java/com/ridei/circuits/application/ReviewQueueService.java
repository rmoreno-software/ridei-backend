package com.ridei.circuits.application;

import com.ridei.circuits.application.port.in.GetReviewQueueUseCase;
import com.ridei.circuits.domain.model.PageResult;
import com.ridei.circuits.domain.model.ReviewItem;
import com.ridei.circuits.domain.port.out.VenueRepositoryPort;

/** Cua de revisió del catàleg (C§1.3): perímetres pendents i portes pendents. */
public class ReviewQueueService implements GetReviewQueueUseCase {

    private final VenueRepositoryPort repository;

    public ReviewQueueService(VenueRepositoryPort repository) {
        this.repository = repository;
    }

    @Override
    public PageResult<ReviewItem> reviewQueue(ReviewQueueQuery query) {
        return repository.findReviewQueue(query.venueId(), query.includeOptional(), query.page());
    }
}
