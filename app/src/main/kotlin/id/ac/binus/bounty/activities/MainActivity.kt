package id.ac.binus.bounty.activities

import android.app.DatePickerDialog
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Parcelable
import android.util.Log
import android.util.SparseArray
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.os.BundleCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import id.ac.binus.bounty.R
import android.widget.Toast
import id.ac.binus.bounty.adapters.ChallengeAdapter
import id.ac.binus.bounty.adapters.LeaderboardAdapter
import id.ac.binus.bounty.adapters.LeaderboardItem
import id.ac.binus.bounty.adapters.PortfolioChallengeAdapter
import id.ac.binus.bounty.data.FirebaseBountyRepository
import id.ac.binus.bounty.data.FirebaseSocialRepository
import id.ac.binus.bounty.data.SocialUser
import id.ac.binus.bounty.models.Challenge
import id.ac.binus.bounty.models.User
import id.ac.binus.bounty.network.ApiClient
import id.ac.binus.bounty.network.RandomUserApi
import id.ac.binus.bounty.network.RandomUserResponse
import id.ac.binus.bounty.utils.AppTutorialController
import id.ac.binus.bounty.utils.AppTutorialOverlay
import id.ac.binus.bounty.utils.ChallengeDisplay
import id.ac.binus.bounty.utils.ScreenInsets
import id.ac.binus.bounty.utils.SessionManager
import id.ac.binus.bounty.utils.ViewMotion
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException

class MainActivity : AppCompatActivity() {
    private var navigation: BottomNavigationView? = null
    private var selectedDestination = R.id.nav_home
    private var currentScreenView: View? = null
    private var feedRequest = 0
    private var feedAdapter: ChallengeAdapter? = null
    private var homeHeaderAdapter: HomeHeaderAdapter? = null
    private var balanceRequest = 0
    private var myChallengesRawList: List<Challenge> = emptyList()
    private var isMyChallengesOwnSelected: Boolean = true
    private var myChallengesSearchQuery: String = ""
    private var createScreen: View? = null
    private var createState: SparseArray<Parcelable>? = null
    private lateinit var publishModel: PublishModel
    private lateinit var demoUsersModel: DemoUsersModel
    private var leaderboardAdapter: LeaderboardAdapter? = null
    private var leaderboardRawChallenges: List<Challenge> = emptyList()
    private var isLeaderboardCreatorsSelected: Boolean = true
    private var leaderboardRequest = 0
    private var profilePortfolioAdapter: PortfolioChallengeAdapter? = null
    private var profileRawChallenges: List<Challenge> = emptyList()
    private var profilePortfolioTab = 0
    private var profileRequest = 0
    private var tutorialController: AppTutorialController? = null
    private val backToHome = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (tutorialController?.handleBackPressed() == true) return
            navigation?.setSelectedItemId(R.id.nav_home)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!SessionManager(this).isFirebaseAuthenticated()) {
            openLogin()
            return
        }
        setContentView(R.layout.activity_main)
        ScreenInsets.applyMain(this, findViewById(R.id.nav_card), findViewById(R.id.screen_content))
        navigation = findViewById(R.id.bottom_navigation)
        publishModel = ViewModelProvider(this)[PublishModel::class.java]
        demoUsersModel = ViewModelProvider(this)[DemoUsersModel::class.java]
        createState = savedInstanceState?.let {
            BundleCompat.getSparseParcelableArray(it, "create_state", Parcelable::class.java)
        }
        onBackPressedDispatcher.addCallback(this, backToHome)
        val nav = navigation ?: return
        setupStitchNavigation(nav)
        nav.setOnItemSelectedListener { item ->
            val handled = showScreen(item.itemId)
            if (handled) {
                applyNavSelectionEffect(nav, item.itemId)
                tutorialController?.onDestinationChanged(item.itemId)
            }
            handled
        }
        val destination = savedInstanceState?.getInt("selected_destination", R.id.nav_home) ?: R.id.nav_home
        nav.selectedItemId = if (nav.menu.findItem(destination) == null) R.id.nav_home else destination
        nav.setOnItemReselectedListener { }

        findViewById<AppTutorialOverlay?>(R.id.tutorial_overlay)?.let { overlay ->
            tutorialController = AppTutorialController(
                activity = this,
                overlay = overlay,
                getSelectedDestination = { selectedDestination },
                navigateToDestination = { destId -> navigation?.selectedItemId = destId },
                findNavItemView = { destId -> navigation?.findViewById(destId) },
                onActiveStateChanged = { active ->
                    backToHome.isEnabled = active || selectedDestination != R.id.nav_home
                }
            )
        }
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        if (navigation == null) return
        demoUsersModel.state.observe(this) { state ->
            bindDemoUsers()
            homeHeaderAdapter?.let {
                it.demoUsers = state.users
                it.notifyItemChanged(0)
            }
        }
        if (demoUsersModel.state.value == null) {
            demoUsersModel.load(ApiClient.getApi())
        }
        publishModel.state.observe(this) { state ->
            updatePublishState()
            if (state == PublishModel.SAVED) {
                createScreen = null
                createState = null
                publishModel.state.value = PublishModel.IDLE
                WindowInsetsControllerCompat(window, findViewById(R.id.main)).hide(WindowInsetsCompat.Type.ime())
                val alreadyHome = selectedDestination == R.id.nav_home
                navigation?.selectedItemId = R.id.nav_home
                if (alreadyHome) loadFeed()
                showSnackbar(R.string.challenge_published)
            } else if (state == PublishModel.ERROR) {
                showSnackbar(R.string.challenge_publish_error)
                publishModel.state.value = PublishModel.IDLE
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val session = SessionManager(this)
        val user = session.getCurrentUser()
        if (!session.isFirebaseAuthenticated() || user == null) {
            openLogin()
            return
        }
        bindUser(user)
        tutorialController?.startIfFirstTime(user.id)
    }

    override fun onDestroy() {
        tutorialController?.destroy()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("selected_destination", selectedDestination)
        createScreen?.let {
            createState = SparseArray()
            it.saveHierarchyState(createState)
        }
        outState.putSparseParcelableArray("create_state", createState)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        refreshBalance()
        if (navigation != null && (selectedDestination == R.id.nav_home || selectedDestination == R.id.nav_my_challenges)) loadFeed()
        else if (navigation != null && selectedDestination == R.id.nav_leaderboard) loadLeaderboardData()
        else if (navigation != null && selectedDestination == R.id.nav_profile) {
            SessionManager(this).getCurrentUser()?.let { loadProfilePortfolio(it) }
        }
        if (selectedDestination == R.id.nav_home) {
            homeHeaderAdapter?.let {
                it.followedUserIds = FirebaseSocialRepository.getFollowedIds(this)
                it.notifyItemChanged(0)
            }
        }
    }

    private fun destinationIndex(destination: Int): Int = when (destination) {
        R.id.nav_home -> 0
        R.id.nav_my_challenges -> 1
        R.id.nav_create -> 2
        R.id.nav_leaderboard -> 3
        R.id.nav_profile -> 4
        else -> 0
    }

    private fun showScreen(destination: Int): Boolean {
        val (layout, title) = when (destination) {
            R.id.nav_home -> R.layout.screen_home to R.string.home_title
            R.id.nav_my_challenges -> R.layout.screen_my_challenges to R.string.my_challenges_title
            R.id.nav_create -> R.layout.screen_create to R.string.create_title
            R.id.nav_leaderboard -> R.layout.screen_leaderboard to R.string.leaderboard_title
            R.id.nav_profile -> R.layout.screen_profile to R.string.profile_title
            else -> return false
        }
        val content = findViewById<FrameLayout>(R.id.screen_content)
        val outgoingView = currentScreenView
        val oldIndex = destinationIndex(selectedDestination)
        val newIndex = destinationIndex(destination)
        if (selectedDestination == R.id.nav_create && destination != R.id.nav_create && createScreen != null) {
            createScreen?.clearFocus()
            WindowInsetsControllerCompat(window, content).hide(WindowInsetsCompat.Type.ime())
        }

        val incomingView: View = if (destination == R.id.nav_create) {
            if (createScreen == null) {
                createScreen = layoutInflater.inflate(layout, content, false).also { screen ->
                    createState?.let(screen::restoreHierarchyState)
                    val pubBtn = screen.findViewById<View>(R.id.publish_button)
                    ViewMotion.applySpringPress(pubBtn) { publishChallenge() }
                    screen.findViewById<TextInputLayout>(R.id.create_deadline_layout)
                        .setEndIconOnClickListener { chooseDeadline() }
                }
            }
            (createScreen!!.parent as? ViewGroup)?.removeView(createScreen)
            createScreen!!
        } else {
            layoutInflater.inflate(layout, content, false)
        }

        if (outgoingView == null || destination == selectedDestination) {
            content.removeAllViews()
            content.addView(incomingView)
            ViewMotion.animateEntrance(incomingView)
        } else {
            ViewMotion.animateHorizontalTabSwap(
                container = content,
                outgoingView = outgoingView,
                incomingView = incomingView,
                slideLeft = newIndex > oldIndex
            )
        }
        currentScreenView = incomingView
        if (destination == R.id.nav_create) updatePublishState()
        val toolbar = findViewById<MaterialToolbar>(R.id.main_toolbar)
        val insetsController = WindowInsetsControllerCompat(window, window.decorView)
        val rootLayout = findViewById<View>(R.id.main)
        toolbar.setTitle(title)
        if (destination == R.id.nav_my_challenges || destination == R.id.nav_home || destination == R.id.nav_profile) {
            toolbar.visibility = View.GONE
            rootLayout?.setBackgroundResource(R.color.bounty_primary)
            insetsController.isAppearanceLightStatusBars = false
        } else if (destination == R.id.nav_leaderboard) {
            toolbar.visibility = View.GONE
            rootLayout?.setBackgroundResource(R.color.bounty_orange_hero)
            insetsController.isAppearanceLightStatusBars = false
        } else {
            toolbar.visibility = View.VISIBLE
            rootLayout?.setBackgroundResource(R.color.bounty_background)
            insetsController.isAppearanceLightStatusBars =
                resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
        }
        selectedDestination = destination
        backToHome.isEnabled = destination != R.id.nav_home || tutorialController?.isActive == true
        val user = SessionManager(this).getCurrentUser()
        if (destination == R.id.nav_profile) {
            setupProfileScreen(user, incomingView)
        } else if (destination == R.id.nav_leaderboard) {
            setupLeaderboardScreen(incomingView)
        } else if (destination == R.id.nav_home || destination == R.id.nav_my_challenges) {
            val list = incomingView.findViewById<RecyclerView>(R.id.challenge_list)
            list.layoutManager = LinearLayoutManager(this)
            feedAdapter = ChallengeAdapter { challenge ->
                startActivity(Intent(this, ChallengeDetailActivity::class.java)
                    .putExtra(ChallengeDetailActivity.EXTRA_CLOUD_CHALLENGE_ID, challenge.cloudId))
            }
            list.itemAnimator = null
            if (destination == R.id.nav_home) {
                homeHeaderAdapter = HomeHeaderAdapter(
                    user = user,
                    onCreateClick = { navigation?.selectedItemId = R.id.nav_create },
                    onSeeAllClick = { navigation?.selectedItemId = R.id.nav_leaderboard },
                    onFollowToggle = { hunter -> toggleFollowUser(hunter) },
                    onHunterClick = { hunter -> openUserProfile(SocialUser(hunter.id, hunter.name, hunter.email, hunter.avatarUrl)) },
                    onSearchFriendsClick = { openFindFriends() },
                    onChatClick = {
                        startActivity(Intent(this@MainActivity, ChatListActivity::class.java))
                        ViewMotion.applySlideFromRight(this@MainActivity, opening = true)
                    },
                    onLoadHuntersClick = { demoUsersModel.load(ApiClient.getApi()) }
                ).apply {
                    followedUserIds = FirebaseSocialRepository.getFollowedIds(this@MainActivity)
                    demoUsersModel.state.value?.let { demoUsers = it.users }
                }
                list.adapter = ConcatAdapter(homeHeaderAdapter!!, feedAdapter!!)
            } else list.adapter = feedAdapter
            val retryFeed = incomingView.findViewById<View>(R.id.feed_retry)
            ViewMotion.applySpringPress(retryFeed) { loadFeed() }
            if (destination == R.id.nav_my_challenges) {
                val createFirst = incomingView.findViewById<View>(R.id.empty_create_challenge)
                ViewMotion.applySpringPress(createFirst) {
                    navigation?.selectedItemId = R.id.nav_create
                }
                val toggleGroup = incomingView.findViewById<MaterialButtonToggleGroup>(R.id.challenge_toggle_group)
                toggleGroup?.check(if (isMyChallengesOwnSelected) R.id.toggle_own else R.id.toggle_other)
                toggleGroup?.addOnButtonCheckedListener { _, checkedId, isChecked ->
                    if (isChecked) {
                        isMyChallengesOwnSelected = (checkedId == R.id.toggle_own)
                        applyMyChallengesFilter()
                    }
                }
                val searchInput = incomingView.findViewById<TextInputEditText>(R.id.challenge_search_input)
                searchInput?.setText(myChallengesSearchQuery)
                searchInput?.doAfterTextChanged { text ->
                    myChallengesSearchQuery = text?.toString().orEmpty()
                    applyMyChallengesFilter()
                }
            }
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                incomingView.post { loadFeed() }
            }
        }
        user?.let(::bindUser)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            incomingView.post { refreshBalance() }
        }
        return true
    }

    private fun chooseDeadline() {
        val input = createScreen?.findViewById<TextInputEditText>(R.id.create_deadline_input) ?: return
        var selected = LocalDate.now().plusDays(7)
        try {
            selected = LocalDate.parse(input.text?.toString().orEmpty())
        } catch (_: DateTimeParseException) { }
        DatePickerDialog(this, { _, year, month, day ->
            input.setText(LocalDate.of(year, month + 1, day).toString())
            createScreen?.findViewById<TextInputLayout>(R.id.create_deadline_layout)?.error = null
        }, selected.year, selected.monthValue - 1, selected.dayOfMonth).apply {
            datePicker.minDate = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            show()
        }
    }

    private fun publishChallenge() {
        if (publishModel.state.value == PublishModel.SAVING) return
        val user = SessionManager(this).getCurrentUser()
        if (user == null) {
            openLogin()
            return
        }
        val title = inputText(R.id.create_title_input)
        val description = inputText(R.id.create_description_input)
        val rewardText = inputText(R.id.create_reward_input)
        val deadline = inputText(R.id.create_deadline_input)
        val titleValid = title.isNotEmpty() && title.length <= 100
        val descriptionValid = description.isNotEmpty() && description.length <= 2000
        var reward = 0.0
        try {
            if (rewardText.matches(Regex("[0-9]+"))) reward = rewardText.toDouble()
        } catch (_: NumberFormatException) { }
        val rewardValid = reward.isFinite() && reward > 0
        var deadlineValid = false
        try {
            val date = LocalDate.parse(deadline)
            deadlineValid = deadline.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) && !date.isBefore(LocalDate.now())
        } catch (_: DateTimeParseException) { }
        setFormError(R.id.create_title_layout, titleValid, R.string.required_challenge_title)
        setFormError(R.id.create_description_layout, descriptionValid, R.string.required_challenge_description)
        setFormError(R.id.create_reward_layout, rewardValid, R.string.invalid_reward)
        setFormError(R.id.create_deadline_layout, deadlineValid, R.string.invalid_deadline)
        if (!titleValid || !descriptionValid || !rewardValid || !deadlineValid) return
        val challenge = Challenge().apply {
            this.title = title
            this.description = description
            this.reward = reward
            this.deadline = deadline
            creatorId = user.id
            creatorName = user.name
            creatorAvatar = user.avatarUrl
            createdAt = System.currentTimeMillis()
        }
        publishModel.publish(challenge)
    }

    private fun inputText(id: Int): String =
        createScreen?.findViewById<TextInputEditText>(id)?.text?.toString()?.trim().orEmpty()

    private fun setFormError(id: Int, valid: Boolean, message: Int) {
        createScreen?.findViewById<TextInputLayout>(id)?.error = if (valid) null else getString(message)
    }

    private fun updatePublishState() {
        val screen = createScreen ?: return
        val saving = publishModel.state.value == PublishModel.SAVING
        listOf(R.id.create_title_layout, R.id.create_description_layout, R.id.create_reward_layout,
            R.id.create_deadline_layout, R.id.publish_button).forEach { screen.findViewById<View>(it).isEnabled = !saving }
        screen.findViewById<View>(R.id.publish_loading).visibility = if (saving) View.VISIBLE else View.GONE
        screen.findViewById<MaterialButton>(R.id.publish_button).setText(
            if (saving) R.string.publishing_challenge else R.string.publish_action
        )
    }

    private fun loadFeed() {
        val screenId = if (selectedDestination == R.id.nav_my_challenges) R.id.my_challenges_screen else R.id.home_screen
        val isMyChallenges = selectedDestination == R.id.nav_my_challenges
        val user = SessionManager(this).getCurrentUser() ?: return
        val home = currentScreenView?.takeIf { it.id == screenId } ?: findViewById<View>(screenId) ?: return
        val request = ++feedRequest
        home.findViewById<View>(R.id.feed_loading).visibility = View.VISIBLE
        home.findViewById<View>(R.id.feed_message)?.visibility = View.GONE
        home.findViewById<View>(R.id.feed_retry).visibility = View.GONE
        home.findViewById<View>(R.id.empty_create_challenge)?.visibility = View.GONE
        if (!isMyChallenges) {
            homeHeaderAdapter?.isEmpty = false
            homeHeaderAdapter?.errorMessage = null
        }
        FirebaseBountyRepository.loadChallenges(user.id, false) { result ->
            if (isDestroyed || isFinishing || request != feedRequest || currentScreenView !== home) return@loadChallenges
            val list = home.findViewById<RecyclerView>(R.id.challenge_list)
            home.findViewById<View>(R.id.feed_loading).visibility = View.GONE
            if (result.isSuccess) {
                val challenges = result.getOrThrow()
                if (isMyChallenges) {
                    myChallengesRawList = challenges
                    applyMyChallengesFilter()
                } else {
                    feedAdapter?.submitList(challenges)
                    list.visibility = View.VISIBLE
                    homeHeaderAdapter?.isEmpty = challenges.isEmpty()
                    val attempted = challenges.count { it.participantId == user.id }
                    val created = challenges.count { it.creatorId == user.id }
                    val creators = challenges.filter { it.creatorId.isNotEmpty() }
                        .groupBy { it.creatorId }
                        .mapValues { it.value.size }
                    val rankIndex = creators.entries.sortedByDescending { it.value }.indexOfFirst { it.key == user.id }
                    homeHeaderAdapter?.let {
                        it.attemptedCount = attempted
                        it.createdCount = created
                        it.leaderboardRank = if (rankIndex >= 0) rankIndex + 1 else 0
                        it.notifyItemChanged(0)
                    }
                }
            } else {
                Log.e("BountyFeed", "Unable to load challenges", result.exceptionOrNull())
                myChallengesRawList = emptyList()
                feedAdapter?.submitList(emptyList())
                list.visibility = View.GONE
                home.findViewById<TextView>(R.id.feed_message)?.apply {
                    setText(R.string.challenge_load_error)
                    visibility = View.VISIBLE
                }
                home.findViewById<View>(R.id.feed_retry).visibility = View.VISIBLE
                if (!isMyChallenges) {
                    homeHeaderAdapter?.errorMessage = getString(R.string.challenge_load_error)
                }
                showSnackbar(R.string.challenge_load_error)
            }
        }
    }

    private fun applyMyChallengesFilter() {
        if (selectedDestination != R.id.nav_my_challenges) return
        val screen = currentScreenView?.takeIf { it.id == R.id.my_challenges_screen }
            ?: findViewById<View>(R.id.my_challenges_screen) ?: return
        val user = SessionManager(this).getCurrentUser() ?: return
        val list = screen.findViewById<RecyclerView>(R.id.challenge_list)
        val feedMessage = screen.findViewById<TextView>(R.id.feed_message)
        val emptyCreate = screen.findViewById<View>(R.id.empty_create_challenge)

        val baseList = if (isMyChallengesOwnSelected) {
            myChallengesRawList.filter { it.creatorId == user.id || it.participantId == user.id }
        } else {
            myChallengesRawList.filter { it.creatorId != user.id }
        }

        val query = myChallengesSearchQuery.trim()
        val filtered = if (query.isEmpty()) {
            baseList
        } else {
            baseList.filter { challenge ->
                challenge.title.contains(query, ignoreCase = true) ||
                challenge.description.contains(query, ignoreCase = true)
            }
        }

        feedAdapter?.submitList(filtered)

        if (filtered.isEmpty()) {
            list.visibility = View.GONE
            feedMessage?.visibility = View.VISIBLE
            if (query.isNotEmpty()) {
                feedMessage?.text = getString(R.string.no_search_results)
                emptyCreate?.visibility = View.GONE
            } else if (isMyChallengesOwnSelected) {
                feedMessage?.text = getString(R.string.no_my_challenges)
                emptyCreate?.visibility = View.VISIBLE
            } else {
                feedMessage?.text = getString(R.string.no_other_challenges)
                emptyCreate?.visibility = View.GONE
            }
        } else {
            list.visibility = View.VISIBLE
            feedMessage?.visibility = View.GONE
            emptyCreate?.visibility = View.GONE
        }
    }

    private fun toggleFollowUser(targetUser: User) {
        val currentUid = SessionManager(this).getCurrentUser()?.id ?: return
        val social = SocialUser(targetUser.id, targetUser.name, targetUser.email, targetUser.avatarUrl)
        FirebaseSocialRepository.toggleFriend(this, currentUid, social) { nowFriend ->
            val msg = if (nowFriend) "Berteman dengan ${targetUser.name}!" else "Batal berteman dengan ${targetUser.name}"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            homeHeaderAdapter?.let {
                it.followedUserIds = FirebaseSocialRepository.getFollowedIds(this)
                it.notifyItemChanged(0)
            }
        }
    }

    private fun openUserProfile(target: SocialUser) {
        val current = SessionManager(this).getCurrentUser()
        if (current != null && current.id == target.id) {
            navigation?.selectedItemId = R.id.nav_profile
            return
        }
        startActivity(
            Intent(this, UserProfileActivity::class.java)
                .putExtra(UserProfileActivity.EXTRA_USER_ID, target.id)
                .putExtra(UserProfileActivity.EXTRA_USER_NAME, target.name)
                .putExtra(UserProfileActivity.EXTRA_USER_EMAIL, target.email)
                .putExtra(UserProfileActivity.EXTRA_USER_AVATAR, target.avatarUrl)
        )
    }

    private class HomeHeaderAdapter(
        var user: User?,
        private val onCreateClick: () -> Unit,
        private val onSeeAllClick: () -> Unit,
        private val onFollowToggle: (User) -> Unit,
        private val onHunterClick: (User) -> Unit,
        private val onSearchFriendsClick: () -> Unit,
        private val onChatClick: () -> Unit,
        private val onLoadHuntersClick: () -> Unit
    ) : RecyclerView.Adapter<HomeHeaderAdapter.ViewHolder>() {

        var isEmpty: Boolean = false
            set(value) {
                if (field != value) {
                    field = value
                    notifyItemChanged(0)
                }
            }

        var errorMessage: String? = null
            set(value) {
                if (field != value) {
                    field = value
                    notifyItemChanged(0)
                }
            }

        var attemptedCount: Int = 0
        var createdCount: Int = 0
        var leaderboardRank: Int = 0
        var demoUsers: List<User> = emptyList()
        var followedUserIds: Set<String> = emptySet()

        class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView)

        override fun onCreateViewHolder(parent: ViewGroup, type: Int) = ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_home_header, parent, false)
        )

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val currentUser = user
            val root = holder.itemView
            if (currentUser != null) {
                root.findViewById<TextView>(R.id.welcome_text)?.text =
                    root.context.getString(R.string.welcome_user, currentUser.name)
                root.findViewById<TextView>(R.id.demo_balance_amount)?.text =
                    ChallengeDisplay.rupiah(root.context, currentUser.demoBalance)
            }

            root.findViewById<ImageView>(R.id.demo_balance_coin_icon)?.let { coin ->
                ViewMotion.startGentleCoinAnimation(coin)
            }
            val shine = root.findViewById<View>(R.id.demo_balance_shine)
            val balanceContainer = root.findViewById<View>(R.id.demo_balance_container)
            if (shine != null && balanceContainer != null) {
                ViewMotion.startShimmerSweep(shine, balanceContainer)
            }

            root.findViewById<TextView>(R.id.stat_attempted_count)?.text = attemptedCount.toString()
            root.findViewById<TextView>(R.id.stat_created_count)?.text = createdCount.toString()
            root.findViewById<TextView>(R.id.stat_leaderboard_rank)?.text = if (leaderboardRank > 0) "#$leaderboardRank" else "-"

            root.findViewById<View>(R.id.btn_home_search_friends)?.let {
                ViewMotion.applySpringPress(it) { onSearchFriendsClick() }
            }
            root.findViewById<View>(R.id.btn_home_chat)?.let {
                ViewMotion.applySpringPress(it) { onChatClick() }
            }
            root.findViewById<View>(R.id.home_quick_create_btn)?.let {
                ViewMotion.applySpringPress(it) { onCreateClick() }
            }
            root.findViewById<View>(R.id.btn_see_all_hunters)?.let {
                ViewMotion.applySpringPress(it) { onSeeAllClick() }
            }

            val huntersEmptyCard = root.findViewById<View>(R.id.home_hunters_empty_card)
            val huntersScroll = root.findViewById<View>(R.id.home_hunters_scroll)
            val seeAllBtn = root.findViewById<View>(R.id.btn_see_all_hunters)
            val loadHuntersBtn = root.findViewById<View>(R.id.home_hunters_load_btn)

            loadHuntersBtn?.let {
                ViewMotion.applySpringPress(it) { onLoadHuntersClick() }
            }

            if (demoUsers.isEmpty()) {
                huntersEmptyCard?.visibility = View.VISIBLE
                huntersScroll?.visibility = View.GONE
                seeAllBtn?.visibility = View.GONE
            } else {
                huntersEmptyCard?.visibility = View.GONE
                huntersScroll?.visibility = View.VISIBLE
                seeAllBtn?.visibility = View.VISIBLE
            }

            // Followed users container (skip re-inflating if unchanged)
            val container = root.findViewById<LinearLayout>(R.id.home_followed_users_container)
            val signature = demoUsers.take(8).joinToString(",") { "${it.id}:${followedUserIds.contains(it.id)}" }
            if (container != null && container.tag != signature) {
                container.tag = signature
                container.removeAllViews()
                val inflater = LayoutInflater.from(root.context)
                demoUsers.take(8).forEach { hunter ->
                    val hunterView = inflater.inflate(R.layout.item_home_hunter, container, false)
                    hunterView.findViewById<TextView>(R.id.hunter_name).text = hunter.name
                    val img = hunterView.findViewById<ImageView>(R.id.hunter_avatar)
                    Glide.with(img).load(hunter.avatarUrl).placeholder(R.drawable.ic_avatar).error(R.drawable.ic_avatar).circleCrop().into(img)
                    val followBtn = hunterView.findViewById<TextView>(R.id.hunter_follow_btn)
                    val isFollowing = followedUserIds.contains(hunter.id)
                    if (isFollowing) {
                        followBtn.text = "✓ Diikuti"
                        followBtn.setBackgroundResource(R.drawable.bg_btn_duolingo_3d_green)
                    } else {
                        followBtn.text = "+ Ikuti"
                        followBtn.setBackgroundResource(R.drawable.bg_btn_duolingo_3d_primary)
                    }
                    ViewMotion.applySpringPress(hunterView) {
                        onHunterClick(hunter)
                    }
                    ViewMotion.applySpringPress(followBtn) {
                        onFollowToggle(hunter)
                    }
                    container.addView(hunterView)
                }
            }

            val emptyContainer = root.findViewById<View>(R.id.home_empty_container)
            val feedMsg = root.findViewById<TextView>(R.id.feed_message)
            val createBtn = root.findViewById<View>(R.id.home_create_challenge)

            if (errorMessage != null) {
                emptyContainer?.visibility = View.VISIBLE
                feedMsg?.text = errorMessage
                createBtn?.visibility = View.GONE
            } else if (isEmpty) {
                emptyContainer?.visibility = View.VISIBLE
                feedMsg?.setText(R.string.no_available_challenges)
                createBtn?.visibility = View.VISIBLE
                createBtn?.let { ViewMotion.applySpringPress(it) { onCreateClick() } }
            } else {
                emptyContainer?.visibility = View.GONE
            }
        }

        override fun getItemCount() = 1
    }

    private fun refreshBalance() {
        if (navigation == null || (selectedDestination != R.id.nav_home && selectedDestination != R.id.nav_profile)) return
        val session = SessionManager(applicationContext)
        val user = session.getCurrentUser() ?: return
        val request = ++balanceRequest
        FirebaseBountyRepository.loadBalance(user.id) { result ->
            if (isDestroyed || isFinishing || request != balanceRequest) return@loadBalance
            result.onSuccess { balance ->
                session.updateDemoBalance(user.id, balance)
                session.getCurrentUser()?.let(::bindUser)
            }.onFailure { error ->
                Log.e("BountyReward", "Unable to load demo balance", error)
                showSnackbar(R.string.reward_refresh_error)
            }
        }
    }

    private fun bindUser(user: User) {
        findViewById<TextView?>(R.id.demo_balance_amount)?.text = ChallengeDisplay.rupiah(this, user.demoBalance)
        if (selectedDestination == R.id.nav_home) {
            homeHeaderAdapter?.let {
                it.user = user
                it.notifyItemChanged(0)
            }
        } else if (selectedDestination == R.id.nav_profile) {
            findViewById<TextView?>(R.id.profile_name)?.text = user.name
            findViewById<TextView?>(R.id.user_email)?.text = user.email
            findViewById<ImageView?>(R.id.profile_avatar_view)?.let { img ->
                Glide.with(img).load(user.avatarUrl)
                    .placeholder(R.drawable.ic_avatar)
                    .error(R.drawable.ic_avatar)
                    .circleCrop()
                    .into(img)
            }
            findViewById<ImageView?>(R.id.demo_balance_coin_icon)?.let { coin ->
                ViewMotion.startGentleCoinAnimation(coin)
            }
            val shine = findViewById<View?>(R.id.demo_balance_shine)
            val balanceContainer = findViewById<View?>(R.id.demo_balance_container)
            if (shine != null && balanceContainer != null) {
                ViewMotion.startShimmerSweep(shine, balanceContainer)
            }
        }
    }

    private fun bindDemoUsers() {
        val wrapper = findViewById<View?>(R.id.legacy_demo_users_wrapper)
        if (wrapper != null && wrapper.visibility == View.GONE) return
        val list = findViewById<LinearLayout?>(R.id.demo_users_list) ?: return
        val state = demoUsersModel.state.value ?: return
        findViewById<View>(R.id.demo_users_loading).visibility = if (state.loading) View.VISIBLE else View.GONE
        findViewById<View>(R.id.demo_users_error).visibility = if (state.failed) View.VISIBLE else View.GONE
        findViewById<View>(R.id.demo_users_retry).visibility = if (state.failed) View.VISIBLE else View.GONE
        list.removeAllViews()
        state.users.forEach { user ->
            val row = layoutInflater.inflate(R.layout.item_demo_user, list, false)
            row.findViewById<TextView>(R.id.demo_user_name).text = user.name
            row.findViewById<TextView>(R.id.demo_user_email).apply {
                text = user.email
                visibility = if (user.email.isEmpty()) View.GONE else View.VISIBLE
            }
            Glide.with(row.findViewById<ImageView>(R.id.demo_user_avatar)).load(user.avatarUrl)
                .placeholder(R.drawable.ic_avatar).error(R.drawable.ic_avatar).circleCrop()
                .into(row.findViewById(R.id.demo_user_avatar))
            list.addView(row)
        }
    }

    class DemoUsersModel : ViewModel() {
        data class State(
            @JvmField val users: List<User>,
            @JvmField val loading: Boolean,
            @JvmField val failed: Boolean
        )

        @JvmField val state = MutableLiveData<State>()
        private var request: Call<RandomUserResponse>? = null

        fun load(api: RandomUserApi) {
            if (state.value?.loading == true) return
            state.value = State(emptyList(), true, false)
            request = api.getUsers(10).also { current ->
                current.enqueue(object : Callback<RandomUserResponse> {
                    override fun onResponse(call: Call<RandomUserResponse>, response: Response<RandomUserResponse>) {
                        if (call !== request || call.isCanceled) return
                        val users = if (response.isSuccessful) response.body()?.toUsers().orEmpty() else emptyList()
                        if (users.isEmpty()) fallback() else state.value = State(users, false, false)
                    }

                    override fun onFailure(call: Call<RandomUserResponse>, error: Throwable) {
                        if (call !== request || call.isCanceled) return
                        Log.w("BountyApi", "Unable to load demo users", error)
                        fallback()
                    }
                })
            }
        }

        private fun fallback() {
            state.value = State(listOf(User("api_fallback", "Bounty User", "", "", 0.0)), false, true)
        }

        override fun onCleared() {
            request?.cancel()
        }
    }

    private fun setupStitchNavigation(nav: BottomNavigationView) {
        nav.itemIconTintList = null
        nav.post {
            val menuView = nav.getChildAt(0) as? ViewGroup ?: return@post
            val density = resources.displayMetrics.density
            val createSize = (52 * density).toInt()

            for (i in 0 until menuView.childCount) {
                val itemView = menuView.getChildAt(i) as? ViewGroup ?: continue
                if (itemView.id == R.id.nav_create) {
                    val iconView = itemView.findViewById<ImageView>(com.google.android.material.R.id.navigation_bar_item_icon_view)
                    val iconContainer = itemView.findViewById<View>(com.google.android.material.R.id.navigation_bar_item_icon_container)
                    iconView?.layoutParams = iconView?.layoutParams?.apply {
                        width = createSize
                        height = createSize
                    }
                    iconContainer?.layoutParams = iconContainer?.layoutParams?.apply {
                        width = createSize
                        height = createSize
                    }
                    itemView.findViewById<View>(com.google.android.material.R.id.navigation_bar_item_labels_group)?.visibility = View.GONE
                    ViewMotion.applySpringPress(itemView)
                }
            }
            applyNavSelectionEffect(nav, nav.selectedItemId)
        }
    }

    private fun applyNavSelectionEffect(nav: BottomNavigationView, selectedId: Int) {
        nav.post {
            val menuView = nav.getChildAt(0) as? ViewGroup ?: return@post
            for (i in 0 until menuView.childCount) {
                val itemView = menuView.getChildAt(i) as? ViewGroup ?: continue
                val isSelected = itemView.id == selectedId
                val isCreate = itemView.id == R.id.nav_create

                if (isCreate) {
                    itemView.findViewById<View>(com.google.android.material.R.id.navigation_bar_item_labels_group)?.visibility = View.GONE
                    continue
                }

                val iconContainer = itemView.findViewById<View>(com.google.android.material.R.id.navigation_bar_item_icon_container)
                    ?: itemView.findViewById<View>(com.google.android.material.R.id.navigation_bar_item_icon_view)
                val targetScale = if (isSelected) 1.10f else 1.0f
                iconContainer?.animate()
                    ?.scaleX(targetScale)
                    ?.scaleY(targetScale)
                    ?.setDuration(260)
                    ?.setInterpolator(android.view.animation.PathInterpolator(0.42f, 0f, 0.2f, 1f))
                    ?.start()
            }
        }
    }

    private fun openLogin() {
        startActivity(Intent(this, LoginActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    private fun showSnackbar(message: Int) {
        Snackbar.make(findViewById(R.id.main), message, Snackbar.LENGTH_LONG).setAnchorView(navigation).show()
    }

    class PublishModel : ViewModel() {
        @JvmField val state = MutableLiveData(IDLE)

        fun publish(challenge: Challenge) {
            if (state.value == SAVING || state.value == SAVED) return
            state.value = SAVING
            FirebaseBountyRepository.createChallenge(challenge) { result ->
                result.onSuccess { state.value = SAVED }
                    .onFailure { error ->
                        Log.e("BountyCreate", "Unable to publish challenge", error)
                        state.value = ERROR
                    }
            }
        }

        companion object {
            const val IDLE = 0
            const val SAVING = 1
            const val SAVED = 2
            const val ERROR = 3
        }
    }

    private fun setupProfileScreen(user: User?, root: View) {
        val retryUsers = root.findViewById<View?>(R.id.demo_users_retry)
        if (retryUsers != null) {
            ViewMotion.applySpringPress(retryUsers) { demoUsersModel.load(ApiClient.getApi()) }
        }
        if (demoUsersModel.state.value == null) demoUsersModel.load(ApiClient.getApi())
        bindDemoUsers()

        root.findViewById<View?>(R.id.btn_profile_settings)?.let { btn ->
            ViewMotion.applySpringPress(btn) { showProfileSettingsSheet() }
        }
        root.findViewById<View?>(R.id.btn_profile_settings_pill)?.let { btn ->
            ViewMotion.applySpringPress(btn) { showProfileSettingsSheet() }
        }
        root.findViewById<View?>(R.id.btn_profile_create)?.let { btn ->
            ViewMotion.applySpringPress(btn) { navigation?.selectedItemId = R.id.nav_create }
        }
        root.findViewById<View?>(R.id.btn_profile_friends)?.let { btn ->
            ViewMotion.applySpringPress(btn) { openFindFriends() }
        }
        root.findViewById<View?>(R.id.btn_profile_explore_challenges)?.let { btn ->
            ViewMotion.applySpringPress(btn) { navigation?.selectedItemId = R.id.nav_home }
        }

        val currentUser = user ?: return
        val portfolioList = root.findViewById<RecyclerView?>(R.id.profile_portfolio_list)
        if (portfolioList != null) {
            portfolioList.layoutManager = GridLayoutManager(this, 2)
            profilePortfolioAdapter = PortfolioChallengeAdapter(currentUser.id) { challenge ->
                startActivity(
                    Intent(this, ChallengeDetailActivity::class.java)
                        .putExtra(ChallengeDetailActivity.EXTRA_CLOUD_CHALLENGE_ID, challenge.cloudId)
                )
            }
            portfolioList.adapter = profilePortfolioAdapter
            portfolioList.itemAnimator = null
        }

        val toggle = root.findViewById<MaterialButtonToggleGroup?>(R.id.profile_portfolio_toggle)
        toggle?.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            profilePortfolioTab = when (checkedId) {
                R.id.portfolio_tab_joined -> 1
                R.id.portfolio_tab_created -> 2
                else -> 0
            }
            renderOwnPortfolio(currentUser)
        }

        root.findViewById<TextView?>(R.id.profile_stat_friends)?.text =
            FirebaseSocialRepository.getFollowedIds(this).size.toString()

        loadProfilePortfolio(currentUser)
    }

    private fun loadProfilePortfolio(user: User) {
        if (selectedDestination != R.id.nav_profile) return
        val loading = findViewById<View?>(R.id.profile_portfolio_loading)
        loading?.visibility = View.VISIBLE
        findViewById<TextView?>(R.id.profile_stat_friends)?.text =
            FirebaseSocialRepository.getFollowedIds(this).size.toString()

        val request = ++profileRequest
        FirebaseBountyRepository.loadChallenges(user.id, false) { result ->
            if (isDestroyed || isFinishing || request != profileRequest || selectedDestination != R.id.nav_profile) {
                return@loadChallenges
            }
            loading?.visibility = View.GONE
            val all = result.getOrNull().orEmpty()
            profileRawChallenges = all.filter {
                it.creatorId == user.id || it.participantId == user.id
            }
            val joined = profileRawChallenges.count { it.participantId == user.id }
            val created = profileRawChallenges.count { it.creatorId == user.id }
            findViewById<TextView?>(R.id.profile_stat_joined)?.text = joined.toString()
            findViewById<TextView?>(R.id.profile_stat_created)?.text = created.toString()
            renderOwnPortfolio(user)
        }
    }

    private fun renderOwnPortfolio(user: User) {
        if (selectedDestination != R.id.nav_profile) return
        val filtered = when (profilePortfolioTab) {
            1 -> profileRawChallenges.filter { it.participantId == user.id }
            2 -> profileRawChallenges.filter { it.creatorId == user.id }
            else -> profileRawChallenges
        }
        val list = findViewById<RecyclerView?>(R.id.profile_portfolio_list)
        val emptyCard = findViewById<View?>(R.id.profile_portfolio_empty)
        val emptyText = findViewById<TextView?>(R.id.profile_portfolio_empty_text)
        profilePortfolioAdapter?.submitList(filtered)
        if (filtered.isEmpty()) {
            list?.visibility = View.GONE
            emptyCard?.visibility = View.VISIBLE
            emptyText?.setText(R.string.portfolio_empty_self)
        } else {
            list?.visibility = View.VISIBLE
            emptyCard?.visibility = View.GONE
        }
    }

    private fun showProfileSettingsSheet() {
        val dialog = BottomSheetDialog(this)
        val sheet = layoutInflater.inflate(R.layout.dialog_profile_settings, null)
        dialog.setContentView(sheet)

        sheet.findViewById<View?>(R.id.menu_edit_profile)?.setOnClickListener {
            showToast("Profil tersinkronisasi dengan akun login.")
            dialog.dismiss()
        }
        val prefs = getSharedPreferences("bounty_prefs", MODE_PRIVATE)
        sheet.findViewById<com.google.android.material.switchmaterial.SwitchMaterial?>(R.id.switch_notifications)?.apply {
            isChecked = prefs.getBoolean("notifications_enabled", true)
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("notifications_enabled", isChecked).apply()
                showToast(if (isChecked) "Notifikasi tantangan diaktifkan." else "Notifikasi tantangan dinonaktifkan.")
            }
        }
        sheet.findViewById<View?>(R.id.menu_security)?.setOnClickListener {
            showToast("Akun terlindungi oleh autentikasi Firebase.")
            dialog.dismiss()
        }
        sheet.findViewById<View?>(R.id.menu_replay_tutorial)?.setOnClickListener {
            dialog.dismiss()
            tutorialController?.start(fromBeginning = true)
        }
        sheet.findViewById<View?>(R.id.menu_about)?.setOnClickListener {
            showToast("Bounty v1.0.0 • Dibuat untuk Coursework Android.")
            dialog.dismiss()
        }
        sheet.findViewById<View?>(R.id.sheet_logout_button)?.setOnClickListener {
            dialog.dismiss()
            SessionManager(this).logout()
            openLogin()
        }
        dialog.show()
    }

    private fun openFindFriends() {
        startActivity(Intent(this, FindFriendsActivity::class.java))
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun setupLeaderboardScreen(screen: View) {
        val list = screen.findViewById<RecyclerView>(R.id.leaderboard_list)
        list.layoutManager = LinearLayoutManager(this)
        leaderboardAdapter = LeaderboardAdapter { item ->
            openUserProfile(SocialUser(item.userId, item.name, "", item.avatarUrl))
        }
        list.adapter = leaderboardAdapter
        list.itemAnimator = null

        val toggleGroup = screen.findViewById<MaterialButtonToggleGroup>(R.id.leaderboard_toggle_group)
        toggleGroup?.check(if (isLeaderboardCreatorsSelected) R.id.toggle_creators else R.id.toggle_hunters)
        toggleGroup?.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                isLeaderboardCreatorsSelected = (checkedId == R.id.toggle_creators)
                applyLeaderboardData()
            }
        }

        val retryBtn = screen.findViewById<View>(R.id.leaderboard_retry)
        if (retryBtn != null) {
            ViewMotion.applySpringPress(retryBtn) { loadLeaderboardData() }
        }

        loadLeaderboardData()
    }

    private fun loadLeaderboardData() {
        val screen = findViewById<View>(R.id.leaderboard_screen) ?: return
        val loading = screen.findViewById<View>(R.id.leaderboard_loading)
        val errorContainer = screen.findViewById<View>(R.id.leaderboard_error_container)
        val emptyContainer = screen.findViewById<View>(R.id.leaderboard_empty_container)
        val list = screen.findViewById<RecyclerView>(R.id.leaderboard_list)

        loading?.visibility = View.VISIBLE
        errorContainer?.visibility = View.GONE
        emptyContainer?.visibility = View.GONE

        val request = ++leaderboardRequest
        val user = SessionManager(this).getCurrentUser() ?: return
        FirebaseBountyRepository.loadChallenges(user.id, false) { result ->
            if (isDestroyed || isFinishing || request != leaderboardRequest || selectedDestination != R.id.nav_leaderboard) return@loadChallenges
            loading?.visibility = View.GONE
            if (result.isSuccess) {
                leaderboardRawChallenges = result.getOrThrow()
                applyLeaderboardData()
            } else {
                Log.e("BountyLeaderboard", "Unable to load leaderboard data", result.exceptionOrNull())
                errorContainer?.visibility = View.VISIBLE
                list?.visibility = View.GONE
                emptyContainer?.visibility = View.GONE
            }
        }
    }

    private fun applyLeaderboardData() {
        val screen = findViewById<View>(R.id.leaderboard_screen) ?: return
        val user = SessionManager(this).getCurrentUser() ?: return
        val list = screen.findViewById<RecyclerView>(R.id.leaderboard_list)
        val emptyContainer = screen.findViewById<View>(R.id.leaderboard_empty_container)
        val emptyMsg = screen.findViewById<TextView>(R.id.leaderboard_empty_message)

        val items = if (isLeaderboardCreatorsSelected) {
            val grouped = leaderboardRawChallenges
                .filter { it.creatorId.isNotEmpty() }
                .groupBy { it.creatorId }
            grouped.map { (creatorId, challenges) ->
                val sample = challenges.first()
                val name = sample.creatorName.ifEmpty { if (creatorId == user.id) user.name else "Creator" }
                val avatar = sample.creatorAvatar.ifEmpty { if (creatorId == user.id) user.avatarUrl else "" }
                LeaderboardItem(
                    rank = 0,
                    userId = creatorId,
                    name = name,
                    avatarUrl = avatar,
                    count = challenges.size,
                    isCreatorCategory = true,
                    isCurrentUser = (creatorId == user.id)
                )
            }.sortedByDescending { it.count }
        } else {
            val grouped = leaderboardRawChallenges
                .filter { !it.participantId.isNullOrEmpty() }
                .groupBy { it.participantId!! }
            grouped.map { (hunterId, challenges) ->
                val sample = challenges.first()
                val name = sample.participantName?.takeIf { it.isNotEmpty() } ?: if (hunterId == user.id) user.name else "Hunter"
                val avatar = if (hunterId == user.id) user.avatarUrl else ""
                LeaderboardItem(
                    rank = 0,
                    userId = hunterId,
                    name = name,
                    avatarUrl = avatar,
                    count = challenges.size,
                    isCreatorCategory = false,
                    isCurrentUser = (hunterId == user.id)
                )
            }.sortedByDescending { it.count }
        }

        val rankedItems = items.mapIndexed { index, item ->
            item.copy(rank = index + 1)
        }

        leaderboardAdapter?.submitList(rankedItems)

        if (rankedItems.isEmpty()) {
            list?.visibility = View.GONE
            emptyContainer?.visibility = View.VISIBLE
            emptyMsg?.text = getString(R.string.no_leaderboard_data)
        } else {
            list?.visibility = View.VISIBLE
            emptyContainer?.visibility = View.GONE
        }
    }
}
