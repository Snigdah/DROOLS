package com.example.droolspoc.lookup;

import com.example.droolspoc.lookup.dto.GetUser;
import com.example.droolspoc.model.User;
import com.example.droolspoc.model.UserBlock;
import com.example.droolspoc.repository.UserBlockRepository;
import com.example.droolspoc.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * User lookups, shared by all three flows (one META_RULE_FLOW_LOOKUP row per flow that uses them).
 *
 * <p>Scenarios covered:</p>
 * <ul>
 *   <li><b>One service, two methods, the same parameter DTO</b> ({@link GetUser}): {@code user(GetUser)} and
 *       {@code userBlock(GetUser)}. METHOD_NAME says which method a row calls; TARGET_NAME ({@code user} /
 *       {@code userBlock}) keeps the two results apart in the context map.</li>
 *   <li><b>Overloads</b> (rule-engine 4.2.0): {@code user(GetUser)} and {@code user(String)} have the same name.
 *       The library picks the method by the parameter types of the row's META_RULE_FLOW_LOOKUP_PARAM rows: TRANSFER and
 *       LOAN register {@code user(GetUser)} (DTO mode), ACCOUNT_CLOSURE registers {@code user(String)} with
 *       SOURCE_PROPERTY {@code userId} (value mode).</li>
 * </ul>
 *
 * <p>The library calls these methods through the Spring proxy on virtual threads, in parallel, so each
 * method runs in its own read-only transaction.</p>
 */
@Service
public class UserLookupService {

    private final UserRepository userRepository;
    private final UserBlockRepository userBlockRepository;

    // Constructor injection: both repositories are required.
    public UserLookupService(UserRepository userRepository, UserBlockRepository userBlockRepository) {
        this.userRepository = userRepository;
        this.userBlockRepository = userBlockRepository;
    }

    /**
     * Context key {@code user} (TRANSFER, LOAN): the user's KYC state. A missing user is a business error, so the
     * method throws; the library stops the request at once (fail fast) and rethrows this exception unchanged,
     * which Spring turns into HTTP 422.
     *
     * @param dto DTO mode - {@code userId} copied from the request by name
     */
    @Transactional(readOnly = true)
    public User user(GetUser dto) {
        return findUser(dto.getUserId());
    }

    /**
     * Context key {@code user} (ACCOUNT_CLOSURE): the same lookup, called with a single value.
     *
     * @param userId value mode - the request's {@code userId} (META_RULE_FLOW_LOOKUP_PARAM.SOURCE_PROPERTY = userId)
     */
    @Transactional(readOnly = true)
    public User user(String userId) {
        return findUser(userId);
    }

    /**
     * Context key {@code userBlock}: the block-list row, or {@code null} when the user is not on the list.
     *
     * <p>Scenario covered: <b>returning null is not a failure</b>. The library stores null under the key and
     * every rule condition that reads {@code userBlock.*} is simply false (its null guard fails).</p>
     */
    @Transactional(readOnly = true)
    public UserBlock userBlock(GetUser dto) {
        return userBlockRepository.findFirstByUserId(dto.getUserId()).orElse(null);
    }

    private User findUser(String userId) {
        return userRepository.findFirstByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "No user for userId=" + userId));
    }
}
