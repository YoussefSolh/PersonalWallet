package com.youssefsolh.personalwallet.di

import com.youssefsolh.personalwallet.domain.loans.LoanUseCase
import com.youssefsolh.personalwallet.domain.usecase.RuleOwner
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class LoansModule {
    @Binds
    abstract fun bindRuleOwner(loans: LoanUseCase): RuleOwner
}
