package com.btcompany.btdocuments.domain.parser

import com.btcompany.btdocuments.domain.model.Block

/** Shared result type for text-producing parsers. */
data class ParsedText(
    val blocks: List<Block>,
    val plainText: String,
)
