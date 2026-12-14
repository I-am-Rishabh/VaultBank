package com.vaultbank.account;

import com.vaultbank.account.dto.AccountResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * MapStruct generates this implementation at compile time: plain getter/constructor calls,
 * no reflection. Because unmappedTargetPolicy=ERROR (see pom.xml), a new DTO field
 * that nobody maps breaks the build instead of silently being null.
 */
@Mapper
public interface AccountMapper {

    @Mapping(target = "openedAt", source = "createdAt")
    AccountResponse toResponse(Account account);
}
