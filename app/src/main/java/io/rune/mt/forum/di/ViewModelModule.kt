// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.di

import io.rune.mt.forum.ui.page.forum.ForumDraftsViewModel
import io.rune.mt.forum.ui.page.forum.ForumBoardSettingsViewModel
import io.rune.mt.forum.ui.page.forum.ForumCommentFilterViewModel
import io.rune.mt.forum.ui.page.forum.ForumFavoritesViewModel
import io.rune.mt.forum.ui.page.forum.ForumMessagesViewModel
import io.rune.mt.forum.ui.page.forum.ForumNoticesViewModel
import io.rune.mt.forum.ui.page.forum.ForumSearchHistoryViewModel
import io.rune.mt.forum.ui.page.forum.ForumSearchViewModel
import io.rune.mt.forum.ui.page.forum.ForumSignInViewModel
import io.rune.mt.forum.ui.page.forum.ForumThreadCacheViewModel
import io.rune.mt.forum.ui.page.forum.ForumThreadHistoryViewModel
import io.rune.mt.forum.ui.page.forum.ForumProfileViewModel
import io.rune.mt.forum.ui.page.forum.ForumViewModel
import io.rune.mt.forum.ui.page.forum.NewThreadViewModel
import io.rune.mt.forum.ui.page.login.LoginViewModel
import io.rune.mt.forum.ui.page.miuix.settings.ForumPluginViewModel
import io.rune.mt.forum.ui.page.miuix.settings.PluginRunLogViewModel
import io.rune.mt.forum.ui.page.plugin.PluginScreenViewModel
import io.rune.mt.forum.ui.page.main.settings.AccountViewModel
import io.rune.mt.forum.ui.page.main.settings.SettingsSharedViewModel
import io.rune.mt.forum.ui.page.main.settings.home.HomePageViewModel
import io.rune.mt.forum.ui.page.main.settings.preferred.PreferredViewModel
import io.rune.mt.forum.ui.page.main.settings.preferred.about.AboutViewModel
import io.rune.mt.forum.ui.page.main.settings.preferred.mcp.McpSettingsViewModel
import io.rune.mt.forum.ui.page.main.settings.preferred.theme.ThemeSettingsViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val viewModelModule = module {
    viewModelOf(::SettingsSharedViewModel)
    viewModelOf(::HomePageViewModel)
    viewModelOf(::PreferredViewModel)
    viewModelOf(::ThemeSettingsViewModel)
    viewModelOf(::McpSettingsViewModel)
    viewModelOf(::AboutViewModel)
    viewModelOf(::ForumViewModel)
    viewModelOf(::ForumMessagesViewModel)
    viewModelOf(::ForumNoticesViewModel)
    viewModelOf(::ForumSearchViewModel)
    viewModelOf(::ForumSearchHistoryViewModel)
    viewModelOf(::ForumProfileViewModel)
    viewModelOf(::ForumFavoritesViewModel)
    viewModelOf(::ForumSignInViewModel)
    viewModelOf(::ForumDraftsViewModel)
    viewModelOf(::ForumThreadHistoryViewModel)
    viewModelOf(::ForumThreadCacheViewModel)
    viewModelOf(::ForumCommentFilterViewModel)
    viewModelOf(::ForumBoardSettingsViewModel)
    viewModelOf(::NewThreadViewModel)
    viewModelOf(::LoginViewModel)
    viewModelOf(::AccountViewModel)
    viewModelOf(::ForumPluginViewModel)
    viewModelOf(::PluginRunLogViewModel)
    viewModelOf(::PluginScreenViewModel)
}
