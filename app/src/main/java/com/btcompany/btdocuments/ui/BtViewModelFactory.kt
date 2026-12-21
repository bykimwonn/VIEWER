package com.btcompany.btdocuments.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.btcompany.btdocuments.BTApp

/**
 * Factory helper: pulls the [BTApp] out of CreationExtras so ViewModels stay
 * constructor-injected without any DI framework.
 */
@Suppress("UNCHECKED_CAST")
fun <T : ViewModel> btViewModelFactory(create: (BTApp, CreationExtras) -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        override fun <VM : ViewModel> create(modelClass: Class<VM>, extras: CreationExtras): VM {
            val app = extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as BTApp
            return create(app, extras) as VM
        }
    }
