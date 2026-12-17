package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.ConsolidatedInvoiceScreen
import com.example.ui.screens.CustomersScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InvoiceEditorScreen
import com.example.ui.screens.InvoiceHistoryScreen
import com.example.ui.screens.ProductsScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.FactorYarTheme
import com.example.ui.viewmodel.ConsolidatedViewModel
import com.example.ui.viewmodel.CustomersViewModel
import com.example.ui.viewmodel.FactorYarViewModelFactory
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.InvoiceEditorViewModel
import com.example.ui.viewmodel.InvoiceHistoryViewModel
import com.example.ui.viewmodel.ProductsViewModel
import com.example.ui.viewmodel.ReportsViewModel
import com.example.ui.viewmodel.SettingsViewModel

object FactorYarRoutes {
    const val HOME = "home"
    const val NEW_INVOICE = "invoice_editor"
    const val EDIT_INVOICE = "invoice_editor/{invoiceId}"
    const val INVOICE_HISTORY = "invoice_history"
    const val CUSTOMERS = "customers"
    const val PRODUCTS = "products"
    const val CONSOLIDATED = "consolidated"
    const val CONSOLIDATED_FOR_CUSTOMER = "consolidated/{customerId}"
    const val REPORTS = "reports"
    const val SETTINGS = "settings"

    fun editInvoice(invoiceId: Long): String = "invoice_editor/$invoiceId"
    fun consolidatedForCustomer(customerId: Long): String = "consolidated/$customerId"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE),
      navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE)
    )
        val app = application as FactorYarApp
        val factory = FactorYarViewModelFactory(app.container)
        setContent {
            FactorYarTheme {
                FactorYarNavGraph(factory = factory)
            }
        }
    }
}

@Composable
fun FactorYarNavGraph(factory: FactorYarViewModelFactory) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = FactorYarRoutes.HOME,
        enterTransition = {
            slideIntoContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.Start,
                animationSpec = tween(220)
            ) + fadeIn(animationSpec = tween(220))
        },
        exitTransition = {
            slideOutOfContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.Start,
                animationSpec = tween(220)
            ) + fadeOut(animationSpec = tween(180))
        },
        popEnterTransition = {
            slideIntoContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.End,
                animationSpec = tween(220)
            ) + fadeIn(animationSpec = tween(220))
        },
        popExitTransition = {
            slideOutOfContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.End,
                animationSpec = tween(220)
            ) + fadeOut(animationSpec = tween(180))
        }
    ) {
        composable(FactorYarRoutes.HOME) {
            val vm: HomeViewModel = viewModel(factory = factory)
            HomeScreen(
                viewModel = vm,
                onNewInvoice = { navController.navigate(FactorYarRoutes.NEW_INVOICE) },
                onPreviousInvoices = { navController.navigate(FactorYarRoutes.INVOICE_HISTORY) },
                onCustomers = { navController.navigate(FactorYarRoutes.CUSTOMERS) },
                onProducts = { navController.navigate(FactorYarRoutes.PRODUCTS) },
                onReports = { navController.navigate(FactorYarRoutes.REPORTS) },
                onSettings = { navController.navigate(FactorYarRoutes.SETTINGS) },
                onConsolidatedInvoice = { navController.navigate(FactorYarRoutes.CONSOLIDATED) }
            )
        }

        composable(FactorYarRoutes.NEW_INVOICE) {
            val vm: InvoiceEditorViewModel = viewModel(factory = factory)
            InvoiceEditorScreen(
                invoiceId = null,
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onSavedDone = {
                    navController.popBackStack(FactorYarRoutes.HOME, inclusive = false)
                }
            )
        }

        composable(
            route = FactorYarRoutes.EDIT_INVOICE,
            arguments = listOf(navArgument("invoiceId") { type = NavType.LongType })
        ) { backStackEntry ->
            val invoiceId = backStackEntry.arguments?.getLong("invoiceId")
            val vm: InvoiceEditorViewModel = viewModel(factory = factory)
            InvoiceEditorScreen(
                invoiceId = invoiceId,
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onSavedDone = { navController.popBackStack() }
            )
        }

        composable(FactorYarRoutes.INVOICE_HISTORY) {
            val vm: InvoiceHistoryViewModel = viewModel(factory = factory)
            InvoiceHistoryScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onEditInvoice = { id -> navController.navigate(FactorYarRoutes.editInvoice(id)) },
                onOpenConsolidated = { navController.navigate(FactorYarRoutes.CONSOLIDATED) }
            )
        }

        composable(FactorYarRoutes.CUSTOMERS) {
            val vm: CustomersViewModel = viewModel(factory = factory)
            CustomersScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onOpenConsolidatedForCustomer = { customerId ->
                    navController.navigate(FactorYarRoutes.consolidatedForCustomer(customerId))
                },
                onEditInvoice = { invoiceId ->
                    navController.navigate(FactorYarRoutes.editInvoice(invoiceId))
                }
            )
        }

        composable(FactorYarRoutes.PRODUCTS) {
            val vm: ProductsViewModel = viewModel(factory = factory)
            ProductsScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        composable(FactorYarRoutes.CONSOLIDATED) {
            val vm: ConsolidatedViewModel = viewModel(factory = factory)
            ConsolidatedInvoiceScreen(
                preselectedCustomerId = null,
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = FactorYarRoutes.CONSOLIDATED_FOR_CUSTOMER,
            arguments = listOf(navArgument("customerId") { type = NavType.LongType })
        ) { backStackEntry ->
            val customerId = backStackEntry.arguments?.getLong("customerId")
            val vm: ConsolidatedViewModel = viewModel(factory = factory)
            ConsolidatedInvoiceScreen(
                preselectedCustomerId = customerId,
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        composable(FactorYarRoutes.REPORTS) {
            val vm: ReportsViewModel = viewModel(factory = factory)
            ReportsScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        composable(FactorYarRoutes.SETTINGS) {
            val vm: SettingsViewModel = viewModel(factory = factory)
            SettingsScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
