package com.ridei.circuits.application.port.in;

import com.ridei.circuits.application.ReviewQueueQuery;
import com.ridei.circuits.domain.model.PageResult;
import com.ridei.circuits.domain.model.ReviewItem;

/** Cua de revisió del catàleg (C§1.3). */
public interface GetReviewQueueUseCase {

    PageResult<ReviewItem> reviewQueue(ReviewQueueQuery query);
}
