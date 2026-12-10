package com.akhana.akhana_admin.service;

import com.akhana.akhana_admin.dto.CustomerReturnRequest;
import com.akhana.akhana_admin.dto.CustomerReturnResponse;
import com.akhana.akhana_admin.dto.VoidFinancialTransactionRequest;

import java.util.List;
import java.util.UUID;

/** INV-13: customer returns at the POS, with the cash session open. */
public interface CustomerReturnService {

    CustomerReturnResponse registerReturn(CustomerReturnRequest request, String username);

    CustomerReturnResponse voidReturn(UUID returnId, VoidFinancialTransactionRequest request, String username);

    List<CustomerReturnResponse> getSessionReturns(UUID cashSessionId);
}
